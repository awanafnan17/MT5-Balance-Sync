package org.xmlpull.v1;

import java.io.BufferedReader;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class XmlPullParserFactory {

    public static XmlPullParserFactory newInstance() {
        return new XmlPullParserFactory();
    }

    public XmlPullParser newPullParser() {
        return new SimpleXmlPullParser();
    }

    private static class SimpleXmlPullParser implements XmlPullParser {
        private String content = "";
        private int pos = 0;
        private int eventType = START_DOCUMENT;
        private String currentName = "";
        private final Map<String, String> currentAttributes = new HashMap<>();

        private static final Pattern ATTR_PATTERN = Pattern.compile("([a-zA-Z0-9_:-]+)\\s*=\\s*\"([^\"]*)\"");

        @Override
        public void setInput(Reader in) throws Exception {
            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(in);
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append(" ");
            }
            this.content = sb.toString();
            this.pos = 0;
            this.eventType = START_DOCUMENT;
        }

        @Override
        public int getEventType() {
            return eventType;
        }

        @Override
        public int next() throws Exception {
            currentAttributes.clear();
            currentName = "";

            while (pos < content.length()) {
                int open = content.indexOf('<', pos);
                if (open == -1) {
                    eventType = END_DOCUMENT;
                    return eventType;
                }

                int close = content.indexOf('>', open);
                if (close == -1) {
                    eventType = END_DOCUMENT;
                    return eventType;
                }

                String tag = content.substring(open + 1, close).trim();
                pos = close + 1;

                if (tag.startsWith("?")) {
                    // <?xml ... ?> header, skip
                    continue;
                }

                if (tag.startsWith("/")) {
                    // Closing tag </tag>
                    eventType = END_TAG;
                    currentName = tag.substring(1).trim();
                    return eventType;
                }

                boolean selfClosing = tag.endsWith("/");
                if (selfClosing) {
                    tag = tag.substring(0, tag.length() - 1).trim();
                }

                int firstSpace = tag.indexOf(' ');
                if (firstSpace == -1) {
                    currentName = tag;
                } else {
                    currentName = tag.substring(0, firstSpace);
                    String attrs = tag.substring(firstSpace + 1);
                    Matcher m = ATTR_PATTERN.matcher(attrs);
                    while (m.find()) {
                        currentAttributes.put(m.group(1), m.group(2));
                    }
                }

                if (selfClosing) {
                    // Rewind pos so the next call produces an END_TAG for this self-closing tag
                    pos = open;
                    content = content.substring(0, open) + "</" + currentName + ">" + content.substring(close + 1);
                }

                eventType = START_TAG;
                return eventType;
            }

            eventType = END_DOCUMENT;
            return eventType;
        }

        @Override
        public String getName() {
            return currentName;
        }

        @Override
        public String getAttributeValue(String namespace, String name) {
            return currentAttributes.get(name);
        }
    }
}
