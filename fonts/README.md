# PDF 导出字体

单人档案 PDF 由 PDFBox 直接绘制，**必须是 TTF（TrueType 轮廓）**；OTF（CFF 轮廓）
与可变字体（含 `fvar` 表）PDFBox 2.x 不能正确嵌入，会报「No glyph for U+xxxx」。

## 仓库自带字体

| 文件 | 说明 |
|---|---|
| `NotoSansSC-Regular.ttf` | Noto Sans SC 常规体（字重 400）静态实例，约 11 MB |
| `OFL.txt` | SIL Open Font License 1.1 全文，随字体一起分发 |

来源与处理：

1. 取 Google Fonts 仓库的 `ofl/notosanssc/NotoSansSC[wght].ttf`（可变字体，OFL）。
2. 用 `fonttools varLib.instancer` 固定 `wght=400`，得到静态实例。
3. 删除 cmap 中的康熙部首、兼容汉字等重复码位（U+2E80–U+2FDF、U+F900–U+FAFF 等）
   与 format 14 变体序列表——否则 PDFBox 反查 ToUnicode 会把「生/长/示」映射成
   康熙部首，PDF 里能看、复制出来是乱码。
4. 无二次修改、无子集化，保留完整字符集。

## 路径与配置

| 场景 | 实际路径 | 来源 |
|---|---|---|
| 容器（compose） | `/fonts/NotoSansSC-Regular.ttf` | `docker-compose.yml` 的 `EXPORT_FONT_PATH` + `./fonts:/fonts:ro` 挂载 |
| 后端镜像默认 | `/fonts/NotoSansSC-Regular.ttf` | `backend/Dockerfile` 的 `ENV EXPORT_FONT_PATH` |
| 本地 IDE / `mvn spring-boot:run` | `fonts/NotoSansSC-Regular.ttf` 或 `../fonts/...` | `application.yml` 默认值 + 渲染器按工作目录回退查找 |

换字体：把合法授权的 TTF 放到本目录，设置 `EXPORT_FONT_PATH` 指过去即可，
不需要改代码。字体缺失时导出接口会返回明确错误并列出已尝试的绝对路径，
不会静默生成方块字。

> 本地放的其他 `*.ttf` / `*.ttc` 仍被 `.gitignore` 忽略，只有
> `NotoSansSC-Regular.ttf` 入库。
