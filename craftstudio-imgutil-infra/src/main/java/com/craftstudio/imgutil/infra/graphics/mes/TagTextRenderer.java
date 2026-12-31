package com.craftstudio.imgutil.infra.graphics.mes;

import com.craftstudio.imgutil.infra.graphics.GraphicsTextFonts;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 印版上下标签条共用的文字排版与绘制。 */
final class TagTextRenderer {
    private static final int TAG_DPI = 300;
    private static final int TEXT_HEIGHT = mmToPx(4);
    private static final int LABEL_GAP = mmToPx(5);
    private static final int ROW_STEP = mmToPx(4 + 1.5);
    private static final Pattern LEGACY_FONT =
            Pattern.compile("<font\\s+color=['\"](red|blue)['\"]>|</font>", Pattern.CASE_INSENSITIVE);

    private TagTextRenderer() {
    }

    static int mmToPx(double mm) {
        return Math.max((int) Math.round(mm * TAG_DPI / 25.4), 1);
    }

    record Span(int start, int end, Color color) {}

    record Label(String text, List<Span> spans) {
        TextLayout layout(Graphics2D g) {
            AttributedString styled = new AttributedString(text);
            styled.addAttribute(TextAttribute.FONT, g.getFont());
            styled.addAttribute(TextAttribute.FOREGROUND, Color.BLACK);
            for (Span span : spans) {
                styled.addAttribute(TextAttribute.FOREGROUND, span.color(), span.start(), span.end());
            }
            return new TextLayout(styled.getIterator(), g.getFontRenderContext());
        }
    }

    static List<Label> labels(Params p, boolean doubleSide) {
        return labels(p, doubleSide, false);
    }

    static List<Label> labels(Params p, boolean doubleSide, boolean blueText) {
        List<Label> labels = new ArrayList<>();
        if (p.bool("hasRedoProductionPiece", false)) {
            labels.add(new Label("重做", List.of(new Span(0, 2, Color.RED))));
        }
        labels.add(new Label(p.text("elementB"), List.of()));
        String order = p.text("commonOrderId");
        if (!order.isBlank()) {
            labels.add(new Label(order, doubleSide ? List.of() : List.of(new Span(0, order.length(), Color.BLUE))));
        }
        String main = p.text("elementA");
        labels.add(new Label(main, blueText ? List.of(new Span(0, main.length(), Color.BLUE)) : List.of()));
        List<String> extra = p.strings("elementAExtInfos");
        if (p.values.get("elementAExtRedRanges") instanceof List<?> ranges) {
            // 新版传输纯文本和 [标签下标, 起点, 终点]，下标为 UTF-16 偏移量，终点不包含在内。
            List<Label> fields = extra.stream().map(text -> new Label(text, new ArrayList<>())).toList();
            for (Object range : ranges) {
                if (!(range instanceof List<?> triple) || triple.size() != 3) {
                    throw new IllegalArgumentException("标签标红范围格式错误");
                }
                int index = Integer.parseInt(triple.get(0).toString());
                int start = Integer.parseInt(triple.get(1).toString());
                int end = Integer.parseInt(triple.get(2).toString());
                if (index < 0 || index >= fields.size() || start < 0 || start >= end || end > extra.get(index).length()) {
                    throw new IllegalArgumentException("标签标红范围越界");
                }
                fields.get(index).spans().add(new Span(start, end, Color.RED));
            }
            labels.addAll(fields);
        } else {
            extra.stream().map(TagTextRenderer::legacyLabel).forEach(labels::add);
        }
        return labels.stream().filter(label -> !label.text().isBlank()).toList();
    }

    /** 旧请求可能在同一项中同时标红材料和辅料。逐段解析后只排版实际文字。 */
    private static Label legacyLabel(String source) {
        Matcher tags = LEGACY_FONT.matcher(source);
        StringBuilder text = new StringBuilder();
        List<Span> spans = new ArrayList<>();
        Color color = null;
        int offset = 0;
        while (tags.find()) {
            int start = text.length();
            text.append(source, offset, tags.start());
            if (color != null && start < text.length()) {
                spans.add(new Span(start, text.length(), color));
            }
            color = tags.group(1) == null ? null : "red".equalsIgnoreCase(tags.group(1)) ? Color.RED : Color.BLUE;
            offset = tags.end();
        }
        text.append(source, offset, source.length());
        return new Label(text.toString(), spans);
    }

    static void draw(Graphics2D canvas, List<Label> labels, int startX, int width, int height, boolean centerInk) {
        Graphics2D g = (Graphics2D) canvas.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            String text = labels.stream().map(Label::text).collect(Collectors.joining());
            g.setFont(GraphicsTextFonts.productionMark(text, TEXT_HEIGHT));
            // 换行、旋转中心和横向偏移均使用最终绘制的同一个 TextLayout。
            List<TextLayout> layouts = labels.stream().map(label -> label.layout(g)).toList();
            int split = 0;
            int x = startX;
            for (TextLayout layout : layouts) {
                int end = x + (int) Math.ceil(layout.getAdvance());
                if (split > 0 && end > width) {
                    break;
                }
                split++;
                x = end + LABEL_GAP;
            }
            if (layouts.isEmpty()) return;
            boolean wrap = split < layouts.size();
            FontMetrics metrics = g.getFontMetrics();
            int baseline = (height - metrics.getHeight() - (wrap ? ROW_STEP : 0)) / 2 + metrics.getAscent();
            // 文字先倒转。普通标签沿用行框中心，规范化侧标按实际字形的总高度居中。
            double flippedBaseline = centerInk ? centeredBaseline(layouts, split, height)
                    : baseline - 2 * metrics.getAscent() + metrics.getHeight();
            drawRow(g, layouts.subList(0, split), startX, flippedBaseline);
            if (wrap) {
                drawRow(g, layouts.subList(split, layouts.size()), startX, flippedBaseline + ROW_STEP);
            }
        } finally {
            g.dispose();
        }
    }

    private static double centeredBaseline(List<TextLayout> layouts, int split, int height) {
        double top = Double.POSITIVE_INFINITY;
        double bottom = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < layouts.size(); i++) {
            var bounds = layouts.get(i).getBounds();
            int offset = i < split ? 0 : ROW_STEP;
            top = Math.min(top, offset - bounds.getMaxY());
            bottom = Math.max(bottom, offset - bounds.getMinY());
        }
        return (height - (bottom - top)) / 2 - top;
    }

    private static void drawRow(Graphics2D g, List<TextLayout> row, int x, double flippedBaseline) {
        AffineTransform original = g.getTransform();
        for (TextLayout layout : row) {
            int width = (int) Math.ceil(layout.getAdvance());
            g.translate(x + width, flippedBaseline);
            g.scale(-1, -1);
            layout.draw(g, 0, 0);
            g.setTransform(original);
            x += width + LABEL_GAP;
        }
    }
}
