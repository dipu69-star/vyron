package io.github.dipu69_star.vyron;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Parser for WebDAV PROPFIND multistatus responses, 2.4. Pure Java
 * (javax.xml is part of both the desktop JVM and Android), so it can
 * be tested off-device. Elements are matched by local name, so any
 * namespace prefix the server chooses (usually "D:") works.
 */
public final class WebDavParser {

    private WebDavParser() { }

    /**
     * Parses a multistatus document into the children of
     * {@code requestPath} (the collection that was PROPFIND-ed; its own
     * response entry is skipped).
     */
    public static List<NetEntry> parse(InputStream xml, String requestPath)
            throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        // XXE hardening: a hostile server must not read local files.
        try {
            factory.setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
        }
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        Document doc = factory.newDocumentBuilder().parse(xml);

        String self = stripTrailingSlash(requestPath);
        List<NetEntry> out = new ArrayList<>();
        NodeList responses = doc.getElementsByTagNameNS("*", "response");
        if (responses.getLength() == 0) {
            responses = doc.getElementsByTagName("response");
        }
        for (int i = 0; i < responses.getLength(); i++) {
            Element resp = (Element) responses.item(i);
            String href = childText(resp, "href");
            if (href == null || href.isEmpty()) continue;
            String path = percentDecode(pathOf(href));
            if (path.isEmpty()) continue;
            if (stripTrailingSlash(path).equals(self)) continue; // the folder itself

            boolean dir = false;
            long size = -1;
            Element prop = firstDescendant(resp, "prop");
            if (prop != null) {
                Element rt = firstChild(prop, "resourcetype");
                if (rt != null && firstChild(rt, "collection") != null) {
                    dir = true;
                }
                String len = childText(prop, "getcontentlength");
                if (len != null) {
                    try {
                        size = Long.parseLong(len.trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            String name = NetFiles.baseName(path);
            if (name.isEmpty()) continue;
            out.add(new NetEntry(name, path, dir, dir ? -1 : size));
        }
        return out;
    }

    /** href may be an absolute path or a full URL; keep only the path. */
    private static String pathOf(String href) {
        String h = href.trim();
        int scheme = h.indexOf("://");
        if (scheme >= 0) {
            int slash = h.indexOf('/', scheme + 3);
            return slash >= 0 ? h.substring(slash) : "/";
        }
        return h;
    }

    private static String stripTrailingSlash(String p) {
        if (p == null) return "";
        String s = p;
        while (s.length() > 1 && s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * Decodes %XX escapes as UTF-8 bytes. Unlike URLDecoder, a literal
     * '+' stays a plus -- in a URL path it is not a space.
     */
    static String percentDecode(String s) {
        StringBuilder out = new StringBuilder(s.length());
        byte[] bytes = new byte[s.length()];
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    bytes[n++] = (byte) (hi * 16 + lo);
                    i += 2;
                    continue;
                }
            }
            if (n > 0) {
                out.append(new String(bytes, 0, n,
                        java.nio.charset.StandardCharsets.UTF_8));
                n = 0;
            }
            out.append(c);
        }
        if (n > 0) {
            out.append(new String(bytes, 0, n,
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        return out.toString();
    }

    private static Element firstChild(Element parent, String localName) {
        NodeList kids = parent.getChildNodes();
        for (int i = 0; i < kids.getLength(); i++) {
            Node k = kids.item(i);
            if (k.getNodeType() == Node.ELEMENT_NODE
                    && localName.equals(localName(k))) {
                return (Element) k;
            }
        }
        return null;
    }

    private static Element firstDescendant(Element parent, String localName) {
        NodeList all = parent.getElementsByTagNameNS("*", localName);
        if (all.getLength() > 0) return (Element) all.item(0);
        NodeList plain = parent.getElementsByTagName(localName);
        return plain.getLength() > 0 ? (Element) plain.item(0) : null;
    }

    private static String childText(Element parent, String localName) {
        Element e = firstDescendant(parent, localName);
        if (e == null) return null;
        String t = e.getTextContent();
        return t == null ? null : t.trim();
    }

    private static String localName(Node n) {
        String ln = n.getLocalName();
        if (ln != null) return ln;
        String name = n.getNodeName();
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }
}
