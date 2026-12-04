package com.college.growth.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.DefaultApplicationArguments;

/**
 * schema 版本守卫单测。
 *
 * <p>核心风险：数据库版本高于镜像迁移时不能静默启动。这里钉死「高于 → 启动失败」与
 * 「一致 / 无迁移 / Flyway 关闭 → 放行」三类路径。</p>
 */
@ExtendWith(MockitoExtension.class)
class FlywaySchemaGuardTest {

    @Mock
    private Flyway flyway;

    @Mock
    private MigrationInfoService infoService;

    @Mock
    private MigrationInfo current;

    @Mock
    private ObjectProvider<Flyway> flywayProvider;

    @Test
    @DisplayName("数据库版本高于镜像最高迁移：启动失败，并提示重建镜像")
    void failsWhenSchemaIsAheadOfImage() {
        when(flywayProvider.getIfAvailable()).thenReturn(flyway);
        when(flyway.info()).thenReturn(infoService);
        when(infoService.current()).thenReturn(current);
        when(current.getVersion()).thenReturn(MigrationVersion.fromVersion("4"));
        // Flyway 会把「库里存在、镜像里没有」的 V4 也放进 all()，状态为 MISSING_SUCCESS；
        // 它不能被当成镜像内迁移，否则守卫失效。
        MigrationInfo[] all = new MigrationInfo[]{
                migration("1", MigrationState.SUCCESS),
                migration("2", MigrationState.SUCCESS),
                migration("3", MigrationState.SUCCESS),
                migration("4", MigrationState.MISSING_SUCCESS)};
        when(infoService.all()).thenReturn(all);

        FlywaySchemaGuard guard = new FlywaySchemaGuard(flywayProvider);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> guard.run(new DefaultApplicationArguments(new String[0])));
        assertTrue(ex.getMessage().contains("V4"));
        assertTrue(ex.getMessage().contains("V3"));
        assertTrue(ex.getMessage().contains("docker compose up -d --build backend"));
    }

    @Test
    @DisplayName("数据库版本等于镜像最高迁移：放行")
    void passesWhenVersionMatches() {
        when(flywayProvider.getIfAvailable()).thenReturn(flyway);
        when(flyway.info()).thenReturn(infoService);
        when(infoService.current()).thenReturn(current);
        when(current.getVersion()).thenReturn(MigrationVersion.fromVersion("6"));
        MigrationInfo[] all = new MigrationInfo[]{
                migration("1", MigrationState.SUCCESS),
                migration("2", MigrationState.SUCCESS),
                migration("3", MigrationState.SUCCESS),
                migration("4", MigrationState.SUCCESS),
                migration("5", MigrationState.SUCCESS),
                migration("6", MigrationState.SUCCESS)};
        when(infoService.all()).thenReturn(all);

        FlywaySchemaGuard guard = new FlywaySchemaGuard(flywayProvider);

        assertDoesNotThrow(() -> guard.run(new DefaultApplicationArguments(new String[0])));
    }

    @Test
    @DisplayName("数据库版本低于镜像最高迁移（迁移尚未执行完）：放行，交给 Flyway 处理")
    void passesWhenImageIsNewer() {
        when(flywayProvider.getIfAvailable()).thenReturn(flyway);
        when(flyway.info()).thenReturn(infoService);
        when(infoService.current()).thenReturn(current);
        when(current.getVersion()).thenReturn(MigrationVersion.fromVersion("4"));
        MigrationInfo[] all = new MigrationInfo[]{
                migration("1", MigrationState.SUCCESS),
                migration("4", MigrationState.SUCCESS),
                migration("5", MigrationState.PENDING),
                migration("6", MigrationState.PENDING)};
        when(infoService.all()).thenReturn(all);

        FlywaySchemaGuard guard = new FlywaySchemaGuard(flywayProvider);

        assertDoesNotThrow(() -> guard.run(new DefaultApplicationArguments(new String[0])));
    }

    @Test
    @DisplayName("空库或 Flyway 关闭：不拦截启动")
    void passesWhenNoCurrentVersionOrFlywayDisabled() {
        when(flywayProvider.getIfAvailable()).thenReturn(null);
        FlywaySchemaGuard disabled = new FlywaySchemaGuard(flywayProvider);
        assertDoesNotThrow(() -> disabled.run(new DefaultApplicationArguments(new String[0])));

        when(flywayProvider.getIfAvailable()).thenReturn(flyway);
        when(flyway.info()).thenReturn(infoService);
        when(infoService.current()).thenReturn(null);
        FlywaySchemaGuard empty = new FlywaySchemaGuard(flywayProvider);
        assertDoesNotThrow(() -> empty.run(new DefaultApplicationArguments(new String[0])));
    }

    private MigrationInfo migration(String version, MigrationState state) {
        MigrationInfo info = org.mockito.Mockito.mock(MigrationInfo.class);
        when(info.getVersion()).thenReturn(MigrationVersion.fromVersion(version));
        when(info.getState()).thenReturn(state);
        return info;
    }
}
