#!/usr/bin/env python3
"""接口对齐检查（API drift）。

解决的是「前端调了后端没有的接口」这一类事故：这类请求会被 Spring 当成静态资源，
抛 NoResourceFoundException；如果异常处理器只做了 Exception 兜底，就会变成
500 EC-50001「系统繁忙」，把版本错配误诊成服务故障。

检查三项，任一不过即退出码 1：

1. **源码路由对齐**：`frontend/src/api/*.ts` 里出现的每个 url，后端都要有对应映射。
   能抓到「前端先合、后端没跟上」「路径拼错」。
2. **契约对齐**：`openapi.yaml` 里声明的 path，后端都要有实现。能抓到「文档写了没实现」。
3. **构建产物完整**（传入 `--jar` 时）：源码里的每个 `*Controller` 都要在 jar 里。
   能抓到「打包漏类」「镜像是旧版本」——线上那次 500 就是这一项能拦住的。

只做静态解析，不启动 Spring、不连数据库，CI 里裸跑即可（仅需 Python 3 标准库）。
路由前缀允许写成常量（`XxxConstants.API_BASE_PATH`），会做递归求值。
"""

from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BACKEND_SRC = ROOT / "backend" / "src" / "main" / "java"
FRONTEND_API = ROOT / "frontend" / "src" / "api"
OPENAPI = ROOT / "openapi.yaml"
CONTEXT_PATH = "/api"

ANNOTATION = re.compile(r"@(\w+Mapping)\s*(?:\(([^)]*)\))?", re.S)
PATH_LITERAL = re.compile(r'"([^"]*)"')
BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
FRONTEND_URL = re.compile(r"url:\s*(?:'([^']+)'|`([^`]+)`)")
TEMPLATE_EXPR = re.compile(r"\$\{[^}]*\}")
CONST_DEF = re.compile(r"(?:static\s+final|final\s+static)\s+String\s+(\w+)\s*=\s*([^;]+);")
CLASS_DECL = re.compile(r"\b(?:class|interface|enum)\s+(\w+)")
ANNOTATION_ARG_PREFIX = re.compile(r"^(?:value|path)\s*=\s*")

VERBS = {
    "GetMapping": "GET",
    "PostMapping": "POST",
    "PutMapping": "PUT",
    "DeleteMapping": "DELETE",
    "PatchMapping": "PATCH",
    "RequestMapping": "ANY",
}


def strip_comments(text: str) -> str:
    """去掉块注释与整行注释。只删以 // 开头的行，避免误伤字符串里的 http://。"""
    text = BLOCK_COMMENT.sub("", text)
    return "\n".join(line for line in text.splitlines() if not line.lstrip().startswith("//"))


def collect_constants() -> dict[str, dict[str, str]]:
    """收集 `static final String` 常量，按「类名.常量名」与常量名两种键存放。

    同名常量在多个类里取值不同时，简单名置为不可用，只走限定名，避免张冠李戴。
    """
    qualified: dict[str, str] = {}
    simple: dict[str, str] = {}
    ambiguous: set[str] = set()

    for file in BACKEND_SRC.rglob("*.java"):
        text = strip_comments(file.read_text(encoding="utf-8"))
        match = CLASS_DECL.search(text)
        if not match:
            continue
        class_name = match.group(1)
        for name, expr in CONST_DEF.findall(text):
            qualified[f"{class_name}.{name}"] = expr.strip()
            if name in simple and simple[name] != expr.strip():
                ambiguous.add(name)
            simple.setdefault(name, expr.strip())

    for name in ambiguous:
        simple.pop(name, None)
    return {"qualified": qualified, "simple": simple}


def resolve_path(expr: str | None, constants: dict[str, dict[str, str]], depth: int = 0) -> str:
    """把注解参数求值成路径字符串：字面量、常量引用、简单拼接都支持。"""
    if not expr or depth > 8:
        return ""
    expr = ANNOTATION_ARG_PREFIX.sub("", expr.strip()).strip()
    if not expr:
        return ""

    if re.fullmatch(r'"[^"]*"', expr):
        return expr[1:-1]

    if "+" in expr:
        return "".join(resolve_path(part, constants, depth + 1) for part in expr.split("+"))

    if re.fullmatch(r"(?:[A-Za-z_]\w*\.)*[A-Za-z_]\w*", expr):
        if expr in constants["qualified"]:
            return resolve_path(constants["qualified"][expr], constants, depth + 1)
        if expr in constants["simple"]:
            return resolve_path(constants["simple"][expr], constants, depth + 1)
        return ""

    literal = PATH_LITERAL.search(expr)
    return literal.group(1) if literal else ""


def join_path(*parts: str) -> str:
    segments = [p.strip("/") for p in parts if p and p.strip("/")]
    return "/" + "/".join(segments) if segments else "/"


def normalize(path: str) -> str:
    """统一成 /api/xxx：补前缀、去尾斜杠、合并重复斜杠。"""
    path = re.sub(r"/+", "/", path.strip())
    if not path.startswith("/"):
        path = "/" + path
    if path != "/" and path.endswith("/"):
        path = path[:-1]
    if path in ("", "/"):
        return CONTEXT_PATH
    if path == CONTEXT_PATH or path.startswith(CONTEXT_PATH + "/"):
        return path
    return CONTEXT_PATH + path


def parse_backend_routes() -> tuple[set[tuple[str, str]], set[str]]:
    """返回 ({(method, path)}, {controller 类名})。method 为 ANY 表示未限定。"""
    constants = collect_constants()
    routes: set[tuple[str, str]] = set()
    controllers: set[str] = set()

    for file in sorted(BACKEND_SRC.rglob("*Controller.java")):
        controllers.add(file.stem)
        text = strip_comments(file.read_text(encoding="utf-8"))

        class_match = CLASS_DECL.search(text)
        class_at = class_match.start() if class_match else len(text)

        prefix = ""
        for ann, args in ANNOTATION.findall(text[:class_at]):
            if ann == "RequestMapping":
                prefix = resolve_path(args, constants)
                break

        parsed = 0
        for ann, args in ANNOTATION.findall(text[class_at:]):
            if ann not in VERBS:
                continue
            sub = resolve_path(args, constants)
            routes.add((VERBS[ann], normalize(join_path(prefix, sub))))
            parsed += 1

        if parsed == 0:
            print(f"[warn] {file.name} 未解析到路由注解", file=sys.stderr)

    return routes, controllers


def parse_frontend_routes() -> set[str]:
    routes: set[str] = set()
    for file in sorted(FRONTEND_API.glob("*.ts")):
        if file.name in {"types.ts", "constants.ts"}:
            continue
        text = strip_comments(file.read_text(encoding="utf-8"))
        for single, template in FRONTEND_URL.findall(text):
            raw = (single or template).strip()
            if raw.startswith(("http://", "https://")) or not raw.startswith("/"):
                continue
            raw = TEMPLATE_EXPR.sub("{}", raw)
            routes.add(normalize(raw.split("?")[0]))
    return routes


def parse_openapi_paths() -> set[str]:
    paths: set[str] = set()
    in_paths = False
    for line in OPENAPI.read_text(encoding="utf-8").splitlines():
        if re.match(r"^paths:\s*$", line):
            in_paths = True
            continue
        if not in_paths:
            continue
        if line and not line.startswith(" "):
            break
        match = re.match(r"^  (/\S*):\s*$", line)
        if match:
            paths.add(normalize(match.group(1)))
    return paths


def segments(path: str) -> list[str]:
    return [s for s in path.strip("/").split("/") if s]


def is_placeholder(seg: str) -> bool:
    return seg == "{}" or (seg.startswith("{") and seg.endswith("}"))


def matches(expected: str, actual: str) -> bool:
    left, right = segments(expected), segments(actual)
    if len(left) != len(right):
        return False
    return all(is_placeholder(a) or is_placeholder(b) or a == b for a, b in zip(left, right))


def check_jar(jar_path: Path, controllers: set[str]) -> list[str]:
    if not jar_path.exists():
        return [f"找不到构建产物：{jar_path}"]
    with zipfile.ZipFile(jar_path) as jar:
        in_jar = {
            Path(name).stem
            for name in jar.namelist()
            if name.endswith("Controller.class") and "$" not in name
        }
    return [
        f"jar 中缺少控制器：{name}（源码有、产物没有，镜像/构建产物已落后于代码）"
        for name in sorted(controllers - in_jar)
    ]


def main() -> int:
    parser = argparse.ArgumentParser(description="检查前端调用、OpenAPI 契约与后端实现是否对齐")
    parser.add_argument("--jar", type=Path, help="后端可执行 jar，传入时额外校验 Controller 是否齐全")
    args = parser.parse_args()

    backend_routes, controllers = parse_backend_routes()
    frontend_routes = parse_frontend_routes()
    openapi_paths = parse_openapi_paths()
    backend_paths = {p for _, p in backend_routes}

    problems: list[str] = []

    missing_for_frontend = sorted(
        p for p in frontend_routes if not any(matches(p, b) for b in backend_paths)
    )
    if missing_for_frontend:
        problems.append(
            "前端调用了后端不存在的接口（运行时 404，若异常处理器兜底就会显示「系统繁忙」）：\n"
            + "\n".join(f"  - {p}" for p in missing_for_frontend)
        )

    missing_for_contract = sorted(
        p for p in openapi_paths if not any(matches(p, b) for b in backend_paths)
    )
    if missing_for_contract:
        problems.append(
            "openapi.yaml 声明了但后端没有实现：\n"
            + "\n".join(f"  - {p}" for p in missing_for_contract)
        )

    if args.jar:
        problems.extend(check_jar(args.jar, controllers))

    print(f"后端路由 {len(backend_routes)} 条（{len(controllers)} 个 Controller）")
    print(f"前端调用 {len(frontend_routes)} 条，openapi 声明 {len(openapi_paths)} 条")

    if problems:
        print("\n[FAIL] 接口未对齐：", file=sys.stderr)
        for problem in problems:
            print(problem, file=sys.stderr)
        return 1

    print("[PASS] 前端调用、OpenAPI 契约与后端实现一致")
    return 0


if __name__ == "__main__":
    sys.exit(main())
