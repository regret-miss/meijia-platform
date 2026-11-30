package org.ruoyi.nail.consumer.provider;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class DevSmsCodeSenderTest {
    @Test void codeIsEchoedOnlyWhenTheDevEchoSwitchIsOn() {
        assertEquals("123456", new DevSmsCodeSender(true).send("13800000001", "123456"));
    }

    @Test void devChannelWithoutEchoStillSendsNothing() {
        assertNull(new DevSmsCodeSender(false).send("13800000001", "123456"));
    }
}