package org.ruoyi.nail.reception.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ReceptionOutputValidatorTest {
    private final ReceptionOutputValidator validator = new ReceptionOutputValidator(new ReceptionProperties());

    @Test
    void rejectsUnverifiedPricesAndInternalFields() {
        List<KnowledgeEvidence> evidence = List.of(
            new KnowledgeEvidence(1L, 1, "款式", "适合冷白皮", "STYLE", 0.9));

        assertFalse(validator.validate("这款只要¥299", evidence).accepted());
        assertFalse(validator.validate("tenant_id 是 1001", evidence).accepted());
        assertTrue(validator.validate("这款更适合冷白皮，实际价格请以门店价目为准。", evidence).accepted());
    }
}
