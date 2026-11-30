package org.ruoyi.nail.reception.tool;

public interface ReceptionTool {
    ReceptionCapability capability();

    ReceptionToolResult execute(ReceptionToolRequest request);
}
