package org.ruoyi.nail.tryon;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.measure.MeasureDecoder;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.freeze.model",matches=".+")
class FreezeRealModelTest {
    @Test void trainedRfDetrProcessesAnExistingRealValidationHandWithoutMillis() throws Exception {
        try(var model=new MeasureDecoder(Path.of(System.getProperty("nail.test.freeze.model")))){
            var image=MeasureDecoder.readImage(Files.readAllBytes(Path.of(System.getProperty("nail.test.freeze.photo"))));
            var result=FreezeGeometry.result(image.getWidth(),image.getHeight(),model.detect(image));
            assertEquals(5,result.nails().size());assertTrue(result.qualityFlags().isEmpty());
        }
    }
}
