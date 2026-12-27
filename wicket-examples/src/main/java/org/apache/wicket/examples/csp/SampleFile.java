/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wicket.examples.csp;

import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A file served by a resource. Most of them show something in a colour they name, and carry a
 * script that changes that colour when a browser opens the file. The audio and the video file are
 * read from the files next to this class: the opening bars of Beethoven's Ode to Joy, synthesized
 * for this example, and the Wicket mark pulsing to them.
 *
 * @param name
 *            the file name
 * @param contentTypes
 *            the content types the file is served with, one at a time
 * @param content
 *            the file itself
 */
record SampleFile(String name, List<String> contentTypes, byte[] content) implements Serializable {
	/** Stands for a response without a {@code Content-Type} header. */
	static final String NO_CONTENT_TYPE = "";

	private static final String GREEN_AND_BOLD = "This text should be green and bold";

	private static final String PDF_TEXT = "A PDF viewer that runs the script of this document " +
		"shows this green text in red";

	private static final String SCRIPT = "document.getElementById('%s').setAttribute('%s', '%s');";

	private static final String BODY = "<body><p>%s</p><p>" +
		"<font id=\"text\" color=\"green\"><b>" + GREEN_AND_BOLD + "</b></font></p><script>" +
		SCRIPT.formatted("text", "color", "red") + "</script></body>";

	private static final String HTML = "<html>" + BODY + "</html>";

	static final List<SampleFile> ALL = List.of(
		new SampleFile("sample.html", List.of("text/html", "unknown/unknown", NO_CONTENT_TYPE),
			"<!DOCTYPE html>" + HTML.formatted("HTML file")),
		new SampleFile("sample.svg", List.of("image/svg+xml", "text/html"), svg()),
		new SampleFile("sample.xml", List.of("text/xml", "application/xml", NO_CONTENT_TYPE),
			"<?xml version=\"1.0\"?><file><name>XML file</name>" +
				"<h:p xmlns:h=\"http://www.w3.org/1999/xhtml\">" +
				"<h:font id=\"text\" color=\"green\"><h:b>" + GREEN_AND_BOLD + "</h:b></h:font>" +
				"<h:script>" +
				SCRIPT.formatted("text", "color", "red") + "</h:script></h:p></file>"),
		new SampleFile("sample.xhtml",
			List.of("application/xhtml+xml", "text/html", NO_CONTENT_TYPE),
			"<?xml version=\"1.0\"?><html xmlns=\"http://www.w3.org/1999/xhtml\">" +
				"<head><title>XHTML file</title></head>" + BODY.formatted("XHTML file") +
				"</html>"),
		new SampleFile("sample.rtf", List.of("text/html"),
			"{\\rtf1\\ansi RTF file " + HTML.formatted("RTF file") + "}"),
		new SampleFile("sample.txt", List.of("text/html", NO_CONTENT_TYPE),
			HTML.formatted("Text file")),
		new SampleFile("sample.pdf", List.of("application/pdf", NO_CONTENT_TYPE), pdf()),
		new SampleFile("sample.mp3", List.of("audio/mpeg"), read("sample.mp3")),
		new SampleFile("sample.mp4", List.of("video/mp4"), read("sample.mp4")));

	SampleFile(String name, List<String> contentTypes, String content)
	{
		this(name, contentTypes, content.getBytes(StandardCharsets.US_ASCII));
	}

	private static byte[] read(String name)
	{
		try (InputStream in = SampleFile.class.getResourceAsStream(name))
		{
			return in.readAllBytes();
		}
		catch (IOException e)
		{
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * @return the mark of the Apache Wicket logo with a caption, and a script that paints the mark
	 *         gray
	 */
	private static String svg()
	{
		return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"300\" height=\"100\">" +
			"<circle id=\"logo\" cx=\"32\" cy=\"32\" r=\"32\" fill=\"#ff9925\"/>" +
			"<path d=\"M 20,20 v 24 h 24 V 20 l -8,16 -4,-8 -4,8 z\" fill=\"#ffffff\"/>" +
			"<text x=\"0\" y=\"90\">The logo should be orange</text>" +
			"<script>" + SCRIPT.formatted("logo", "fill", "gray") + "</script></svg>";
	}

	/**
	 * @return a one page PDF document with the text in a green form field and in a hidden red one,
	 *         and a script that shows the red one in place of the green one when the document is
	 *         opened
	 */
	private static String pdf()
	{
		String title = "BT /F1 18 Tf 20 80 Td (PDF file) Tj ET";
		String field = "<< /Type /Annot /Subtype /Widget /FT /Tx /T (%s) /V (" + PDF_TEXT + ") " +
			"/DA (/F1 12 Tf %s rg) /Rect [20 20 380 50] /P 3 0 R /F %d /Ff 1 >>";
		List<String> objects = List.of(
			"<< /Type /Catalog /Pages 2 0 R /OpenAction 8 0 R /AcroForm << " +
				"/Fields [5 0 R 6 0 R] /NeedAppearances true /DR << /Font << /F1 7 0 R >> >> >> >>",
			"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
			"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 120] /Contents 4 0 R " +
				"/Annots [5 0 R 6 0 R] /Resources << /Font << /F1 7 0 R >> >> >>",
			"<< /Length " + title.length() + " >>\nstream\n" + title + "\nendstream",
			field.formatted("green", "0 0.5 0", 4),
			field.formatted("red", "1 0 0", 6),
			"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>",
			"<< /Type /Action /S /JavaScript /JS (this.getField('green').display = " +
				"display.hidden; this.getField('red').display = display.visible;) >>");

		StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
		StringBuilder xref = new StringBuilder("xref\n0 ").append(objects.size() + 1)
			.append("\n0000000000 65535 f \n");
		for (int i = 0; i < objects.size(); i++)
		{
			xref.append("%010d 00000 n \n".formatted(pdf.length()));
			pdf.append(i + 1).append(" 0 obj\n").append(objects.get(i)).append("\nendobj\n");
		}
		int xrefOffset = pdf.length();
		return pdf.append(xref)
			.append("trailer\n<< /Size ")
			.append(objects.size() + 1)
			.append(" /Root 1 0 R >>\nstartxref\n")
			.append(xrefOffset)
			.append("\n%%EOF\n")
			.toString();
	}
}
