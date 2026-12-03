package pe.edu.utp.Grupo04.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Minimal OOXML export; the dashboard only needs tabular text and numeric cells. */
public final class DashboardWorkbook {
    private static final String SHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PACKAGE_NS = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String CONTENT = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
    private static final String RELS = "<Relationships xmlns=\"" + PACKAGE_NS + "\">";

    private DashboardWorkbook() {}

    public static void write(OutputStream output, Map<String, List<List<Object>>> sheets) throws IOException {
        try (var zip = new ZipOutputStream(output)) {
            var types = new StringBuilder("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                    .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                    .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                    .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"").append(CONTENT).append("sheet.main+xml\"/>");
            var book = new StringBuilder("<workbook xmlns=\"").append(SHEET_NS).append("\" xmlns:r=\"")
                    .append(REL_NS).append("\"><sheets>");
            var relations = new StringBuilder(RELS);
            int index = 0;
            for (var sheet : sheets.entrySet()) {
                int id = ++index;
                String file = "worksheets/sheet" + id + ".xml";
                book.append("<sheet name=\"").append(escape(sheet.getKey())).append("\" sheetId=\"").append(id)
                        .append("\" r:id=\"rId").append(id).append("\"/>");
                types.append("<Override PartName=\"/xl/").append(file).append("\" ContentType=\"")
                        .append(CONTENT).append("worksheet+xml\"/>");
                relations.append(relationship(id, "worksheet", file));
                entry(zip, "xl/" + file, sheetXml(sheet.getValue()));
            }
            entry(zip, "[Content_Types].xml", types.append("</Types>").toString());
            entry(zip, "_rels/.rels", RELS + relationship(1, "officeDocument", "xl/workbook.xml") + "</Relationships>");
            entry(zip, "xl/_rels/workbook.xml.rels", relations.append("</Relationships>").toString());
            entry(zip, "xl/workbook.xml", book.append("</sheets></workbook>").toString());
        }
    }

    private static String sheetXml(List<List<Object>> rows) {
        var xml = new StringBuilder("<worksheet xmlns=\"").append(SHEET_NS).append("\"><sheetData>");
        for (List<Object> row : rows) {
            xml.append("<row>");
            for (Object value : row) {
                if (value instanceof Number) {
                    xml.append("<c><v>").append(value).append("</v></c>");
                } else {
                    xml.append("<c t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(escape(String.valueOf(value))).append("</t></is></c>");
                }
            }
            xml.append("</row>");
        }
        return xml.append("</sheetData></worksheet>").toString();
    }

    private static String relationship(int id, String type, String target) {
        return "<Relationship Id=\"rId" + id + "\" Type=\"" + REL_NS + "/" + type + "\" Target=\"" + target + "\"/>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void entry(ZipOutputStream zip, String path, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
