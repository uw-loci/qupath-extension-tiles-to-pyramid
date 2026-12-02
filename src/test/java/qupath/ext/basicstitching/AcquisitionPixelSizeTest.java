package qupath.ext.basicstitching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import qupath.ext.basicstitching.functions.StitchingGUI;
import qupath.ext.basicstitching.stitching.AcquisitionRecord;

/**
 * A TileConfiguration.txt has no pixel size; the dialog takes the one a QPSC acquisition planned
 * with from its acquisition_metadata.json, and otherwise nothing (no remembered default).
 */
class AcquisitionPixelSizeTest {

    @Test
    void thePixelSizeIsReadBesideOrAboveTheFolder(@TempDir Path tmp) throws Exception {
        Path region = Files.createDirectories(tmp.resolve("67008_51048"));
        Path state = Files.createDirectories(region.resolve("State0"));
        Files.writeString(
                region.resolve(AcquisitionRecord.FILE_NAME),
                "{\"acquisition\":{\"objective\":\"LCPS_OBJECTIVE_20X_POL_001\",\"pixel_size_um\":0.2695}}");
        assertEquals(0.2695, AcquisitionRecord.pixelSizeUm(region));
        assertEquals(0.2695, AcquisitionRecord.pixelSizeUm(state), "a tile folder selected itself");
    }

    @Test
    void missingOrUnusableValuesGiveNothing(@TempDir Path tmp) throws Exception {
        assertNull(AcquisitionRecord.pixelSizeUm(tmp), "no record");
        for (String body : new String[] {
            "{\"acquisition\":{}}",
            "{\"acquisition\":{\"pixel_size_um\":null}}",
            "{\"acquisition\":{\"pixel_size_um\":0}}",
            "{\"acquisition\":{\"pixel_size_um\":\"0.27\"}}",
            "not json"
        }) {
            Files.writeString(tmp.resolve(AcquisitionRecord.FILE_NAME), body);
            assertNull(AcquisitionRecord.pixelSizeUm(tmp), body);
        }
    }

    @Test
    void onlyVectraStitchesWithoutAPixelSize() {
        assertTrue(StitchingGUI.methodNeedsPixelSize("Coordinates in TileConfiguration.txt file"));
        assertTrue(StitchingGUI.methodNeedsPixelSize("Filename[x,y] with coordinates in microns"));
        assertFalse(StitchingGUI.methodNeedsPixelSize("Vectra tiles with metadata"));
    }
}
