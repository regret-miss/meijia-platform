package org.ruoyi.nail.reception.tool;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class NailReceptionToolTest {

    private final NailReceptionTool tool = new NailReceptionTool();

    @Test
    void exposesStableBuiltinToolMetadata() {
        // BuiltinToolProvider 契约：toolName 稳定（SystemToolInitializer 以 name 入库去重）
        assertEquals("nail_reception", tool.getToolName());
        assertNotNull(tool.getDisplayName());
        assertFalse(tool.getDisplayName().isBlank());
        assertNotNull(tool.getDescription());
        assertFalse(tool.getDescription().isBlank());
    }

    @Test
    void rejectsInvalidStoreInfoTypeBeforeTouchingTenantContext() {
        // 参数校验必须在 TenantHelper/Spring 依赖之前完成
        String result = tool.queryStoreInfo("LOCATION");
        assertTrue(result.startsWith("错误：entryType"));
        String blank = tool.queryStoreInfo("  ");
        assertTrue(blank.startsWith("错误：entryType"));
    }
}
