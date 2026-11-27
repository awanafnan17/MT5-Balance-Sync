package org.xmlpull.v1;

import java.io.Reader;

public interface XmlPullParser {
    int START_DOCUMENT = 0;
    int END_DOCUMENT = 1;
    int START_TAG = 2;
    int END_TAG = 3;
    int TEXT = 4;

    void setInput(Reader in) throws Exception;
    int getEventType() throws Exception;
    int next() throws Exception;
    String getName();
    String getAttributeValue(String namespace, String name);
}
