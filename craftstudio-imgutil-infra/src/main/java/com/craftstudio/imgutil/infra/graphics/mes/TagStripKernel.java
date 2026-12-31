package com.craftstudio.imgutil.infra.graphics.mes;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static com.craftstudio.imgutil.infra.graphics.mes.TagTextRenderer.mmToPx;

/** 四种印版文字条共用排版，保留各自的二维码位置、订单号颜色和上下翻转规则。 */
final class TagStripKernel extends LegacySupport {
    private static final int OPEN_BACK_HEIGHT_MM = 20;
    private static final int QR_SIZE_MM = 15;
    private static final int NORMALIZED_QR_SIZE_MM = 10;
    private static final String LEFT_ARROW_URL = "https://craftstudio-mes-test.oss-cn-hangzhou.aliyuncs.com/basetag/basetag-leftarrow.png";
    private static final String RIGHT_ARROW_URL = "https://craftstudio-mes-test.oss-cn-hangzhou.aliyuncs.com/basetag/basetag-rightarrow.png";

    BufferedImage render(String operation, Params p) {
        boolean openBack = "CAIFU_TAG".equals(operation);
        boolean doubleSide = "DOUBLE_TAG".equals(operation);
        String side = "CIRCLE_TAG".equals(operation) ? p.text("normalizedSide") : "";
        boolean normalized = "FRONT".equals(side) || "BACK".equals(side);
        int width = mmToPx(normalized ? p.number("stripWidth", 1) : (int) p.number("stripWidth", 1));
        int height = mmToPx(openBack ? OPEN_BACK_HEIGHT_MM : (int) p.number("stripHeight", 1));
        int maxWidth = Math.min(width, mmToPx(p.number("tagContentMaxWidth", p.number("stripWidth", 1))));
        BufferedImage strip = canvas(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = strip.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            int textLeft = mmToPx(30);
            if (!openBack) {
                int qrLeft = mmToPx(10) + (doubleSide ? 0 : mmToPx(30));
                int qrSize = mmToPx(normalized ? NORMALIZED_QR_SIZE_MM : QR_SIZE_MM);
                String uri = p.text("qrDataUri");
                // 旧版双面对裱偶尔把独立的箭头标记填在二维码字段，不能下载该 URL。
                if (!doubleSide || !(LEFT_ARROW_URL.equals(uri) || RIGHT_ARROW_URL.equals(uri))) {
                    BufferedImage qr = decodeDataUri(uri);
                    if (qr != null) {
                        int qrTop = normalized ? (height - qrSize) / 2 : height - mmToPx(2 + QR_SIZE_MM);
                        g.drawImage(trimWhiteBorder(qr), qrLeft, qrTop, qrSize, qrSize, null);
                    }
                }
                textLeft += qrLeft + qrSize;
            }
            TagTextRenderer.draw(g, TagTextRenderer.labels(p, doubleSide, "BACK".equals(side)),
                    textLeft, maxWidth, height, normalized);
        } finally {
            g.dispose();
        }
        return p.bool("rotate180", false) ? rotateCenter180(strip) : strip;
    }

    private BufferedImage trimWhiteBorder(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int minX = width;
        int minY = height;
        int maxX = -1;
        int maxY = -1;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = source.getRGB(x, y);
                int alpha = (rgb >>> 24) & 0xFF;
                int red = (rgb >>> 16) & 0xFF;
                int green = (rgb >>> 8) & 0xFF;
                int blue = rgb & 0xFF;
                boolean isWhitePixel = alpha == 0 || (red > 245 && green > 245 && blue > 245);
                if (!isWhitePixel) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return source;
        }
        return source.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    private BufferedImage rotateCenter180(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int imageType = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage rotated = canvas(width, height, imageType);
        Graphics2D g = rotated.createGraphics();
        try {
            g.drawImage(source, width, height, -width, -height, null);
        } finally {
            g.dispose();
        }
        return rotated;
    }
}
