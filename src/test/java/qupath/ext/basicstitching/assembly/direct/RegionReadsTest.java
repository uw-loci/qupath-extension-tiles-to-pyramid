package qupath.ext.basicstitching.assembly.direct;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import org.junit.jupiter.api.Test;
import qupath.lib.images.servers.WrappedBufferedImageServer;
import qupath.lib.regions.RegionRequest;

/** A region reaching past the image edge reads as zeros there, at the size QuPath returns for it. */
class RegionReadsTest {

    private static WrappedBufferedImageServer gray(int w, int h) {
        var img = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        var r = img.getRaster();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                r.setSample(x, y, 0, 1 + (x * 7 + y * 13) % 250);
            }
        }
        return new WrappedBufferedImageServer("gray", img);
    }

    private static int[] samples(Raster r, int x, int y, int w, int h) {
        return r.getSamples(x, y, w, h, 0, (int[]) null);
    }

    private static void assertAllZero(int[] values) {
        for (int v : values) {
            assertEquals(0, v);
        }
    }

    @Test
    void anInBoundsRequestReadsExactlyWhatTheServerReturns() throws Exception {
        var server = gray(40, 30);
        var req = RegionRequest.createInstance(server.getPath(), 2.0, 4, 6, 20, 14);
        BufferedImage padded = RegionReads.readRegionPadded(server, req);
        BufferedImage direct = server.readRegion(req);
        assertEquals(direct.getWidth(), padded.getWidth());
        assertArrayEquals(samples(direct.getRaster(), 0, 0, 10, 7), samples(padded.getRaster(), 0, 0, 10, 7));
    }

    @Test
    void theOverhangReadsAsZerosAtFullResolution() throws Exception {
        var server = gray(40, 30);
        // 5 px past the right edge and 3 px past the bottom.
        BufferedImage img = RegionReads.readRegionPadded(
                server, RegionRequest.createInstance(server.getPath(), 1.0, 30, 20, 15, 13));
        assertEquals(15, img.getWidth());
        assertEquals(13, img.getHeight());
        BufferedImage inside = server.readRegion(RegionRequest.createInstance(server.getPath(), 1.0, 30, 20, 10, 10));
        assertArrayEquals(samples(inside.getRaster(), 0, 0, 10, 10), samples(img.getRaster(), 0, 0, 10, 10));
        assertAllZero(samples(img.getRaster(), 10, 0, 5, 13));
        assertAllZero(samples(img.getRaster(), 0, 10, 15, 3));
    }

    @Test
    void aRequestStartingLeftOfAndAboveTheImageIsOffset() throws Exception {
        var server = gray(40, 30);
        BufferedImage img = RegionReads.readRegionPadded(
                server, RegionRequest.createInstance(server.getPath(), 1.0, -4, -2, 10, 8));
        assertEquals(10, img.getWidth());
        assertEquals(8, img.getHeight());
        BufferedImage inside = server.readRegion(RegionRequest.createInstance(server.getPath(), 1.0, 0, 0, 6, 6));
        assertArrayEquals(samples(inside.getRaster(), 0, 0, 6, 6), samples(img.getRaster(), 4, 2, 6, 6));
        assertAllZero(samples(img.getRaster(), 0, 0, 4, 8));
        assertAllZero(samples(img.getRaster(), 0, 0, 10, 2));
    }

    @Test
    void aDownsampledOverhangKeepsTheScaleOfThePixelsInside() throws Exception {
        // 41 px wide image, request 42 px at downsample 2: 21 output columns, the last half outside.
        var server = gray(41, 30);
        BufferedImage img =
                RegionReads.readRegionPadded(server, RegionRequest.createInstance(server.getPath(), 2.0, 0, 0, 42, 30));
        assertEquals(21, img.getWidth());
        assertEquals(15, img.getHeight());
        BufferedImage inside = server.readRegion(RegionRequest.createInstance(server.getPath(), 2.0, 0, 0, 40, 30));
        assertEquals(20, inside.getWidth());
        assertArrayEquals(samples(inside.getRaster(), 0, 0, 20, 15), samples(img.getRaster(), 0, 0, 20, 15));
        assertAllZero(samples(img.getRaster(), 20, 0, 1, 15));
    }

    @Test
    void aRequestMissingTheImageIsAllZeros() throws Exception {
        var server = gray(40, 30);
        BufferedImage img = RegionReads.readRegionPadded(
                server, RegionRequest.createInstance(server.getPath(), 2.0, 50, 0, 20, 10));
        assertEquals(10, img.getWidth());
        assertEquals(5, img.getHeight());
        assertAllZero(samples(img.getRaster(), 0, 0, 10, 5));
    }

    @Test
    void anRgbOverhangStaysRgb() throws Exception {
        var rgb = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 20; y++) {
            for (int x = 0; x < 20; x++) {
                rgb.setRGB(x, y, 0x204060);
            }
        }
        var server = new WrappedBufferedImageServer("rgb", rgb);
        BufferedImage img = RegionReads.readRegionPadded(
                server, RegionRequest.createInstance(server.getPath(), 1.0, 15, 15, 10, 10));
        assertEquals(10, img.getWidth());
        assertEquals(0x204060, img.getRGB(0, 0) & 0xFFFFFF);
        assertEquals(0, img.getRGB(9, 9) & 0xFFFFFF);
    }
}
