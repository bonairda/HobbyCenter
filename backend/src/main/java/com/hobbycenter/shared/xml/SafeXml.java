package com.hobbycenter.shared.xml;

import java.io.IOException;
import java.io.StringReader;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/** Lectura de XML de fuera sin DTD ni entidades externas (XXE). */
public final class SafeXml {

	private SafeXml() {
	}

	/** @throws IllegalArgumentException si no es XML válido */
	public static Document parse(String xml) {
		try {
			DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
			f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			f.setFeature("http://xml.org/sax/features/external-general-entities", false);
			f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
			f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			f.setXIncludeAware(false);
			f.setExpandEntityReferences(false);
			DocumentBuilder b = f.newDocumentBuilder();
			b.setErrorHandler(null);
			return b.parse(new InputSource(new StringReader(xml)));
		}
		catch (ParserConfigurationException | SAXException | IOException ex) {
			throw new IllegalArgumentException("Invalid XML", ex);
		}
	}

	/** Texto del primer elemento con ese nombre; vacío si no está. */
	public static String text(Element e, String tag) {
		NodeList l = e.getElementsByTagName(tag);
		Node n = l.getLength() == 0 ? null : l.item(0);
		return n == null || n.getTextContent() == null ? "" : n.getTextContent().strip();
	}

}
