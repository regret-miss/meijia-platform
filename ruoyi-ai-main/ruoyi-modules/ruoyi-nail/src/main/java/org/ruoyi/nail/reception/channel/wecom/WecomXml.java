package org.ruoyi.nail.reception.channel.wecom;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 企微回调 XML 的极简解析：只读取根节点下的一级 CDATA/文本子节点。
 * 禁用 DTD 与外部实体，回调内容是外部输入，不允许任何实体展开。
 */
public final class WecomXml {

    private WecomXml() {
    }

    public static Map<String, String> parse(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "企微回调报文为空");
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            Element root = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)))
                .getDocumentElement();
            Map<String, String> fields = new LinkedHashMap<>();
            NodeList children = root.getChildNodes();
            for (int index = 0; index < children.getLength(); index++) {
                Node child = children.item(index);
                if (child.getNodeType() == Node.ELEMENT_NODE) {
                    fields.put(child.getNodeName(), child.getTextContent() == null ? "" : child.getTextContent());
                }
            }
            return fields;
        } catch (NailBusinessException invalid) {
            throw invalid;
        } catch (Exception malformed) {
            throw new NailBusinessException(NailErrorCode.RECEPTION_INPUT_INVALID, "企微回调不是有效 XML");
        }
    }
}
