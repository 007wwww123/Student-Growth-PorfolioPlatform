package com.college.growth.config;

import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 数据库 schema 版本守卫。
 *
 * <p>部署时最容易踩的坑不是代码写错，而是<b>容器还在跑旧镜像</b>：数据库已经被新版本迁移到
 * V6，旧镜像（只含 V1–V3）启动时 Flyway 只打一条 WARN 就继续服务，于是新增的迁移从未执行，
 * 新角色、新账号、新字段全部缺失，用户侧只看到「账号或密码错误」或空页面，很难定位。</p>
 *
 * <p>本守卫在 Flyway 迁移完成后运行：只要数据库当前版本高于当前镜像内包含的最高迁移，
 * 就直接让启动失败，并给出可执行的处理方式（重建后端镜像）。宁可启动失败，也不要带着
 * 不完整的 schema 对外服务。</p>
 *
 * <p>Flyway 关闭（{@code FLYWAY_ENABLED=false}）时没有 Flyway Bean，守卫自动跳过，
 * 不改变现有手工维护数据库的部署方式。</p>
 */
@Component
public class FlywaySchemaGuard implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FlywaySchemaGuard.class);

    private final Flyway flyway;

    public FlywaySchemaGuard(ObjectProvider<Flyway> flywayProvider) {
        this.flyway = flywayProvider.getIfAvailable();
    }

    @Override
    public void run(ApplicationArguments args) {
        if (flyway == null) {
            return;
        }
        MigrationInfo current = flyway.info().current();
        if (current == null || current.getVersion() == null) {
            return;
        }
        MigrationVersion latestBundled = latestBundledVersion(flyway.info().all());
        if (latestBundled == null) {
            return;
        }
        if (current.getVersion().compareTo(latestBundled) <= 0) {
            log.info("数据库 schema 版本 V{}，当前镜像最高迁移 V{}，版本一致", current.getVersion(), latestBundled);
            return;
        }

        String message = "数据库 schema 已到 V" + current.getVersion()
                + "，但当前后端镜像最高只包含 V" + latestBundled
                + "，说明正在运行的是旧镜像，新迁移（含新角色/新账号）不会执行。"
                + "请用最新代码重建后端镜像后再启动：docker compose up -d --build backend";
        log.error(message);
        throw new IllegalStateException(message);
    }

    /** 当前镜像内包含的最高迁移版本；忽略没有版本号的可重复迁移与「只在库里、不在镜像里」的迁移。 */
    private MigrationVersion latestBundledVersion(MigrationInfo[] migrations) {
        if (migrations == null || migrations.length == 0) {
            return null;
        }
        MigrationVersion latest = null;
        for (MigrationInfo migration : migrations) {
            if (migration == null || migration.getVersion() == null) {
                continue;
            }
            // MISSING_* / FUTURE_* 表示该版本只在数据库历史里、当前 classpath 并没有对应脚本；
            // 它们正是「旧镜像遇到新库」的证据，不能算进镜像最高版本，否则守卫会失效。
            if (migration.getState() != null && !migration.getState().isResolved()) {
                continue;
            }
            if (latest == null || migration.getVersion().compareTo(latest) > 0) {
                latest = Objects.requireNonNull(migration.getVersion());
            }
        }
        return latest;
    }
}
