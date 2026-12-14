package qupath.ext.basicstitching.assembly.direct;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import org.junit.jupiter.api.Test;
import qupath.lib.awt.common.BufferedImageTools;
import qupath.lib.images.servers.ImageServer;
import qupath.lib.images.servers.PixelType;
import qupath.lib.images.servers.WrappedBufferedImageServer;
import qupath.lib.regions.RegionRequest;

/** Reads through {@link FullResolutionServer}, inside the image and reaching past its edges. */
class FullResolutionServerTest {

    private static final int W = 64;
    private static final int H = 48;

    /** @return a one-channel uint16 image whose value at (x, y) is 1 + x + 100 * y */
    private static ImageServer<BufferedImage> ramp() {
        BufferedImage img = BufferedImageTools.createImage(W, H, PixelType.UINT16, 1);
        WritableRaster r = img.getRaster();
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                r.setSample(x, y, 0, 1 + x + 100 * y);
            }
        }
        return new WrappedBufferedImageServer("ramp", img);
    }

    private static int expected(int x, int y) {
        return x >= 0 && y >= 0 && x < W && y < H ? 1 + x + 100 * y : 0;
    }

    @Test
    void anInsideReadIsTheImage() throws Exception {
        try (var full = new FullResolutionServer(ramp())) {
            Raster r = full.readRegion(RegionRequest.createInstance(full.getPath(), 1.0, 8, 4, 32, 16))
                    .getRaster();
            assertEquals(32, r.getWidth());
            assertEquals(16, r.getHeight());
            assertEquals(expected(8, 4), r.getSample(0, 0, 0));
            assertEquals(expected(39, 19), r.getSample(31, 15, 0));
        }
    }

    @Test
    void aReadPastAnEdgeIsZeroOutsideTheImage() throws Exception {
        try (var full = new FullResolutionServer(ramp())) {
            for (int[] box : new int[][] {{-8, -4, 32, 16}, {W - 8, H - 4, 32, 16}, {W, 0, 16, 16}}) {
                Raster r = full.readRegion(
                                RegionRequest.createInstance(full.getPath(), 1.0, box[0], box[1], box[2], box[3]))
                        .getRaster();
                assertEquals(box[2], r.getWidth());
                assertEquals(box[3], r.getHeight());
                for (int y = 0; y < box[3]; y++) {
                    for (int x = 0; x < box[2]; x++) {
                        assertEquals(expected(box[0] + x, box[1] + y), r.getSample(x, y, 0), "at " + x + "," + y);
                    }
                }
            }
        }
    }

    @Test
    void aDownsampledInsideReadAveragesTheFullResolution() throws Exception {
        try (var full = new FullResolutionServer(ramp())) {
            Raster r = full.readRegion(RegionRequest.createInstance(full.getPath(), 2.0, 0, 0, W, H))
                    .getRaster();
            assertEquals(W / 2, r.getWidth());
            assertEquals(H / 2, r.getHeight());
            double mean = (expected(0, 0) + expected(1, 0) + expected(0, 1) + expected(1, 1)) / 4.0;
            assertEquals(mean, r.getSampleDouble(0, 0, 0), 1.0);
        }
    }
}
