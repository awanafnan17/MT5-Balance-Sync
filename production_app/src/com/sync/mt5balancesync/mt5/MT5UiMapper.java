package com.sync.mt5balancesync.mt5;

import android.graphics.Rect;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MT5UiMapper parses Android UIAutomator XML hierarchy, finds nodes by ranked selectors,
 * calculates bounded touch targets with 15% inner padding, and verifies layout stability.
 */
public class MT5UiMapper {

    private static final Pattern BOUNDS_PATTERN = Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]");

    public static class UiNode {
        public String resourceId = "";
        public String text = "";
        public String contentDesc = "";
        public String className = "";
        public Rect bounds = new Rect();
        public boolean clickable = false;
        public boolean enabled = true;
        public UiNode parent = null;
        public final List<UiNode> children = new ArrayList<>();

        public Rect calculateSafeRegion(float paddingFraction) {
            int width = bounds.width();
            int height = bounds.height();
            int padX = (int) (width * paddingFraction);
            int padY = (int) (height * paddingFraction);

            return new Rect(
                    bounds.left + padX,
                    bounds.top + padY,
                    bounds.right - padX,
                    bounds.bottom - padY
            );
        }

        public int getSafeCenterX() {
            Rect safe = calculateSafeRegion(0.15f);
            return safe.centerX();
        }

        public int getSafeCenterY() {
            Rect safe = calculateSafeRegion(0.15f);
            return safe.centerY();
        }
    }

    public static Rect parseBounds(String boundsStr) {
        if (boundsStr == null) return new Rect();
        Matcher m = BOUNDS_PATTERN.matcher(boundsStr);
        if (m.find()) {
            int left = Integer.parseInt(m.group(1));
            int top = Integer.parseInt(m.group(2));
            int right = Integer.parseInt(m.group(3));
            int bottom = Integer.parseInt(m.group(4));
            return new Rect(left, top, right, bottom);
        }
        return new Rect();
    }

    public static UiNode parseHierarchy(String xmlString) {
        if (xmlString == null || xmlString.trim().isEmpty()) return null;

        try {
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            XmlPullParser parser = factory.newPullParser();
            parser.setInput(new StringReader(xmlString));

            UiNode root = null;
            UiNode current = null;

            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    String tagName = parser.getName();
                    if ("node".equals(tagName)) {
                        UiNode node = new UiNode();
                        node.resourceId = parser.getAttributeValue(null, "resource-id") != null ? parser.getAttributeValue(null, "resource-id") : "";
                        node.text = parser.getAttributeValue(null, "text") != null ? parser.getAttributeValue(null, "text") : "";
                        node.contentDesc = parser.getAttributeValue(null, "content-desc") != null ? parser.getAttributeValue(null, "content-desc") : "";
                        node.className = parser.getAttributeValue(null, "class") != null ? parser.getAttributeValue(null, "class") : "";
                        node.clickable = "true".equalsIgnoreCase(parser.getAttributeValue(null, "clickable"));
                        node.enabled = !"false".equalsIgnoreCase(parser.getAttributeValue(null, "enabled"));
                        node.bounds = parseBounds(parser.getAttributeValue(null, "bounds"));

                        if (current != null) {
                            node.parent = current;
                            current.children.add(node);
                        } else {
                            root = node;
                        }
                        current = node;
                    }
                } else if (eventType == XmlPullParser.END_TAG) {
                    if ("node".equals(parser.getName()) && current != null) {
                        current = current.parent;
                    }
                }
                eventType = parser.next();
            }
            return root;
        } catch (Exception e) {
            return null;
        }
    }

    public static List<UiNode> flatten(UiNode root) {
        List<UiNode> list = new ArrayList<>();
        if (root == null) return list;
        list.add(root);
        for (UiNode child : root.children) {
            list.addAll(flatten(child));
        }
        return list;
    }

    public static UiNode findFirst(UiNode root, MT5Selectors.Selector selector) {
        if (root == null || selector == null) return null;
        List<UiNode> all = flatten(root);
        for (UiNode node : all) {
            if (matches(node, selector)) {
                return node;
            }
        }
        return null;
    }

    public static UiNode findFirst(UiNode root, List<MT5Selectors.Selector> rankedSelectors) {
        if (root == null || rankedSelectors == null) return null;
        for (MT5Selectors.Selector s : rankedSelectors) {
            UiNode match = findFirst(root, s);
            if (match != null) return match;
        }
        return null;
    }

    public static boolean matches(UiNode node, MT5Selectors.Selector s) {
        if (node == null || s == null) return false;

        switch (s.priority) {
            case RESOURCE_ID:
                return s.resourceId.equals(node.resourceId);

            case RESOURCE_ID_RELATIONSHIP:
                if (s.resourceId.equals(node.resourceId)) {
                    if (s.parentResourceId != null && !s.parentResourceId.isEmpty() && node.parent != null) {
                        return s.parentResourceId.equals(node.parent.resourceId);
                    }
                    return true;
                }
                return false;

            case EXACT_TEXT:
                return s.text.equals(node.text);

            case NORMALIZED_TEXT:
                return s.text.trim().equalsIgnoreCase(node.text.trim());

            case CONTENT_DESCRIPTION:
                return s.contentDesc.trim().equalsIgnoreCase(node.contentDesc.trim());

            case CLASS_AND_CONTAINER:
                return s.className.equals(node.className);

            case CALCULATED_BOUNDS:
            default:
                return false;
        }
    }

    /**
     * Verifies layout stability between two snapshots.
     */
    public static boolean isLayoutStable(UiNode treeA, UiNode treeB, String targetResId) {
        if (treeA == null || treeB == null) return false;
        UiNode nodeA = findFirst(treeA, MT5Selectors.Selector.byResourceId(targetResId));
        UiNode nodeB = findFirst(treeB, MT5Selectors.Selector.byResourceId(targetResId));

        if (nodeA == null || nodeB == null) return false;

        boolean boundsEqual = nodeA.bounds.equals(nodeB.bounds);
        boolean textEqual = nodeA.text.equals(nodeB.text);
        return boundsEqual && textEqual;
    }
}
