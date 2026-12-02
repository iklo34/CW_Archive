package ua.kpi.archiver.ui;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.ArchiveFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class PartSizeTest {

    @Test
    void parsesUnitsAndFractions() {
        assertEquals(100L << 20, PartSize.parse("100 МБ"));
        assertEquals(64L << 10, PartSize.parse("64kb"));
        assertEquals(3L << 29, PartSize.parse("1,5 ГБ"));
        assertEquals(-1, PartSize.parse("багато"));
        assertEquals(-1, PartSize.parse(null));
    }

    @Test
    void everyPresetIsValidForEveryFormat() {
        for (String preset : PartSize.PRESETS) {
            for (ArchiveFormat format : ArchiveFormat.values()) {
                assertNull(PartSize.problem(PartSize.parse(preset, format), format), preset + " " + format);
            }
        }
        assertNotNull(PartSize.problem(PartSize.parse("63 КБ"), ArchiveFormat.ZIP));
        assertNotNull(PartSize.problem(PartSize.parse("5 ГБ"), ArchiveFormat.ZIP));
    }
}
