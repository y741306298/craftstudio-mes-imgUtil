package com.craftstudio.imgutil.infra.graphics.mes;

import com.craftstudio.imgutil.domain.graphics.MesSpec;
import com.craftstudio.imgutil.infra.graphics.RenderLimits;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.craftstudio.imgutil.infra.graphics.mes.TagTextRenderer.mmToPx;
import static org.junit.jupiter.api.Assertions.*;

class TagStripKernelTest {
    private final MesCompatibilityRenderer renderer = new MesCompatibilityRenderer(
            new RenderLimits(null), null, null, null, new MesSvgRenderer(null));

    @ParameterizedTest
    @ValueSource(strings = {"CROSS_TAG", "CIRCLE_TAG", "DOUBLE_TAG", "CAIFU_TAG"})
    void printsRedoOnceOnlyWhenRequestedOnBothStrips(String op) throws Exception {
        var params = new HashMap<String, Object>();
        params.put("elementA", "LAYOUT123");
        params.put("stripWidth", 220);
        params.put("stripHeight", 30);
        for (boolean rotate : List.of(false, true)) {
            params.put("rotate180", rotate);
            for (boolean redo : List.of(true, false)) {
                params.put("hasRedoProductionPiece", redo);
                var labels = TagTextRenderer.labels(new Params(params), op.equals("DOUBLE_TAG"));
                assertEquals(redo ? List.of("重做", "LAYOUT123") : List.of("LAYOUT123"),
                        labels.stream().map(TagTextRenderer.Label::text).toList());
                BufferedImage image = render(op, params);
                assertEquals(mmToPx(220), image.getWidth());
                assertEquals(mmToPx(op.equals("CAIFU_TAG") ? 20 : 30), image.getHeight());
                int left = mmToPx(op.equals("CAIFU_TAG") ? 30 : op.equals("DOUBLE_TAG") ? 55 : 85);
                int right = left + mmToPx(9);
                assertEquals(redo, hasColor(image, Color.RED, rotate ? image.getWidth() - right : left,
                        rotate ? image.getWidth() - left : right));
                assertTrue(hasColor(image, Color.BLACK, 0, image.getWidth()));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CROSS_TAG", "CIRCLE_TAG", "DOUBLE_TAG"})
    void twoLegacyColorRunsRenderExactlyLikePlainTextWithRanges(String op) throws Exception {
        var params = new HashMap<String, Object>();
        params.put("stripWidth", 290);
        params.put("stripHeight", 30);
        params.put("elementB", "1.plt");
        params.put("commonOrderId", "ORDER");
        params.put("elementA", "LAYOUT123");
        params.put("qrDataUri", "qr-content:MTIz");
        params.put("elementAExtInfos", List.of("<font color='red'>户内PP背胶120G</font>：<font color='red'>哑膜</font>",
                "覆板：<font color='red'>KT板</font>"));
        var legacy = TagTextRenderer.labels(new Params(params), op.equals("DOUBLE_TAG"));
        BufferedImage oldImage = render(op, params);

        params.put("elementAExtInfos", List.of("户内PP背胶120G：哑膜", "覆板：KT板"));
        params.put("elementAExtRedRanges", List.of(List.of(0, 0, 10), List.of(0, 11, 13), List.of(1, 3, 6)));
        assertEquals(legacy, TagTextRenderer.labels(new Params(params), op.equals("DOUBLE_TAG")));
        assertEquals("户内PP背胶120G：哑膜", legacy.get(3).text());
        assertEquals(2, legacy.get(3).spans().size());
        BufferedImage image = render(op, params);
        int w = image.getWidth(), h = image.getHeight();
        assertArrayEquals(oldImage.getRGB(0, 0, w, h, null, 0, w), image.getRGB(0, 0, w, h, null, 0, w));
        assertTrue(hasColor(image, Color.BLACK, 0, mmToPx(55)));
        assertTrue(hasColor(image, Color.RED, mmToPx(85), w));
        assertEquals(!op.equals("DOUBLE_TAG"), hasColor(image, Color.BLUE, 0, w));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FRONT", "BACK"})
    void normalizedStripCentersTenMillimeterQrAndVisibleText(String side) throws Exception {
        var params = new HashMap<String, Object>();
        params.put("stripWidth", 200);
        params.put("stripHeight", 15);
        params.put("normalizedSide", side);
        params.put("rotate180", true);
        params.put("elementA", "35  箱A  1/1  101.plt");
        params.put("qrDataUri", "qr-content:MTAxLnBsdA==");
        BufferedImage image = render("CIRCLE_TAG", params);
        int boundary = image.getWidth() - mmToPx(60);
        var qr = image.getSubimage(boundary, 0, image.getWidth() - boundary, image.getHeight());
        var bounds = inkBounds(qr);
        assertEquals(mmToPx(10), bounds.width);
        assertEquals(mmToPx(10), bounds.height);
        assertEquals(qr.getHeight() / 2.0, bounds.getCenterY(), 0.5);
        int w = qr.getWidth(), h = qr.getHeight();
        var pixels = new RGBLuminanceSource(w, h, qr.getRGB(0, 0, w, h, null, 0, w));
        assertEquals("101.plt", new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(pixels))).getText());

        var text = image.getSubimage(0, 0, boundary, h);
        assertEquals(h / 2.0, inkBounds(text).getCenterY(), 1);
        assertEquals("FRONT".equals(side), hasColor(text, Color.BLACK, 0, boundary));
        assertEquals("BACK".equals(side), hasColor(text, Color.BLUE, 0, boundary));

        params.remove("qrDataUri");
        params.put("elementA", "123456");
        var plain = render("CIRCLE_TAG", params);
        assertEquals(h / 2.0, inkBounds(plain).getCenterY(), 1);
        assertFalse(hasColor(plain, Color.BLACK, boundary, plain.getWidth()));
        params.put("hasRedoProductionPiece", true);
        params.put("tagContentMaxWidth", 95);
        var wrapped = render("CIRCLE_TAG", params);
        assertTrue(hasColor(wrapped, Color.RED, 0, boundary));
        assertEquals(h / 2.0, inkBounds(wrapped).getCenterY(), 1);
    }

    private java.awt.Rectangle inkBounds(BufferedImage image) {
        var bounds = new java.awt.Rectangle(-1, -1, -1, -1);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) != Color.WHITE.getRGB()) {
                    bounds.add(x, y);
                    bounds.add(x + 1, y + 1);
                }
            }
        }
        return bounds;
    }

    @Test
    void wrapsOnFieldBoundariesAndRetainsRowSpacing() throws Exception {
        var image = render("CIRCLE_TAG", Map.of("stripWidth", 190, "stripHeight", 30,
                "tagContentMaxWidth", 109, "elementA", "AAAAAA",
                "elementAExtInfos", List.of("BBBBBB"), "elementAExtRedRanges", List.of(List.of(0, 0, 6))));
        int width = image.getWidth();
        int half = image.getHeight() / 2;
        var first = image.getSubimage(0, 0, width, half);
        var second = image.getSubimage(0, half, width, half);
        assertTrue(hasColor(first, Color.BLACK, mmToPx(85), width));
        assertFalse(hasColor(first, Color.RED, 0, width));
        assertTrue(hasColor(second, Color.RED, mmToPx(85), width));
        assertFalse(hasColor(second, Color.BLACK, 0, width));
    }

    @Test
    void legacyArrowRemainsSeparateFromDoubleSideQrSlot() throws Exception {
        var params = new HashMap<String, Object>();
        params.put("stripWidth", 180);
        params.put("stripHeight", 30);
        params.put("elementA", "LAYOUT");
        params.put("qrDataUri", "https://craftstudio-mes-test.oss-cn-hangzhou.aliyuncs.com/basetag/basetag-leftarrow.png");
        var image = render("DOUBLE_TAG", params);
        assertFalse(hasColor(image, Color.BLACK, 0, mmToPx(30)));
        assertTrue(hasColor(image, Color.BLACK, mmToPx(55), image.getWidth()));
        params.put("qrDataUri", "https://example.com/not-a-qr.png");
        assertThrows(IllegalArgumentException.class, () -> render("DOUBLE_TAG", params));
    }

    @Test
    void invalidRangeCannotColorAnotherField() {
        var p = new Params(Map.of("elementAExtInfos", List.of("哑膜"), "elementAExtRedRanges", List.of(List.of(0, 0, 3))));
        assertThrows(IllegalArgumentException.class, () -> TagTextRenderer.labels(p, false));
    }

    private BufferedImage render(String op, Map<String, Object> params) throws Exception {
        var out = new ByteArrayOutputStream();
        renderer.render(new MesSpec(op, params), out);
        return ImageIO.read(new ByteArrayInputStream(out.toByteArray()));
    }

    private boolean hasColor(BufferedImage image, Color color, int left, int right) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = left; x < right; x++) {
                if (image.getRGB(x, y) == color.getRGB()) return true;
            }
        }
        return false;
    }
}
