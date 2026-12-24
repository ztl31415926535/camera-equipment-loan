package cn.edu.camera.stats;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parses the FXML with the JDK XML parser (no JavaFX toolkit needed) so broken markup,
 * missing fx:ids, handlers or initially visible zero metrics fail ordinary unit tests.
 */
class StatisticsViewFxmlTest {
    private static final String FX_NS = "http://javafx.com/fxml/1";

    @Test
    void preservesLegacyIdentifiersAndDeclaresNewStateRegions() throws Exception {
        Document document = document();
        Element root = document.getDocumentElement();
        assertEquals("ScrollPane", root.getTagName());
        assertEquals("cn.edu.camera.stats.StatisticsController", root.getAttributeNS(FX_NS, "controller"));
        Map<String, Element> byId = byId(document);
        for (String id : List.of("feedback", "rangeAll", "range30", "refreshButton",
                "metricEquipment", "metricBorrows", "metricFaults", "metricMaintenance",
                "categoryBox", "statusBox", "rankingHost")) {
            assertTrue(byId.containsKey(id), "missing legacy fx:id=" + id);
        }
        for (String id : List.of("loadingPane", "loadingLabel", "statsErrorPane", "statsErrorTitle",
                "statsErrorDetail", "retry", "staleBanner", "staleMessage", "staleRetryButton",
                "statsContent", "scopeNote", "metricEquipmentCaption", "metricBorrowsCaption",
                "metricFaultsCaption", "metricMaintenanceCaption")) {
            assertTrue(byId.containsKey(id), "missing new fx:id=" + id);
        }
        assertEquals("#refresh", byId.get("refreshButton").getAttribute("onAction"));
        assertEquals("#retryLoad", byId.get("retry").getAttribute("onAction"));
        assertEquals("#staleRetry", byId.get("staleRetryButton").getAttribute("onAction"));
        assertEquals("全部时间", byId.get("rangeAll").getAttribute("text"));
        assertEquals("近 30 天", byId.get("range30").getAttribute("text"));
        assertEquals("刷新", byId.get("refreshButton").getAttribute("text"));
        assertEquals("重新加载", byId.get("retry").getAttribute("text"));
        // 控制器只在首次加载失败、错误面板可见时把重试设为默认按钮。
        assertFalse("true".equals(byId.get("retry").getAttribute("defaultButton")));
        assertNull(byId.get("statsErrorPane").getAttributeNode("onAction"));
    }

    @Test
    void initiallyHidesDataAndErrorUntilFirstRealResult() throws Exception {
        Document document = document();
        Map<String, Element> byId = byId(document);
        for (String hidden : List.of("statsContent", "statsErrorPane", "staleBanner")) {
            assertEquals("false", byId.get(hidden).getAttribute("visible"), hidden + " must start hidden");
            assertEquals("false", byId.get(hidden).getAttribute("managed"), hidden + " must not reserve layout");
        }
        assertFalse("false".equals(byId.get("loadingPane").getAttribute("visible")));
        assertFalse("true".equals(byId.get("loadingPane").getAttribute("managed")));
        assertFalse("false".equals(byId.get("loadingPane").getAttribute("managed")));
        assertTrue(byId.get("loadingLabel").getAttribute("text").contains("全部时间"));
        assertEquals("", byId.get("feedback").getAttribute("text"));
        for (String metric : List.of("metricEquipment", "metricBorrows", "metricFaults", "metricMaintenance")) {
            assertEquals("—", byId.get(metric).getAttribute("text"), metric + " must not show a fake zero");
        }
        assertTrue(descendantText(byId.get("statsContent")).contains("—"));
    }

    @Test
    void declaresHonestScopeAndLoadsModuleStylesheet() throws Exception {
        Document document = document();
        Element root = document.getDocumentElement();
        Map<String, Element> byId = byId(document);
        String stylesheets = root.getAttribute("stylesheets");
        assertTrue(stylesheets.contains("@../styles/upgrade.css"), stylesheets);
        assertTrue(stylesheets.contains("@../styles/stats-ux.css"), stylesheets);
        assertEquals("器材总数（当前库存快照）", byId.get("metricEquipmentCaption").getAttribute("text"));
        assertEquals("维修中数量（当前库存快照）", byId.get("metricMaintenanceCaption").getAttribute("text"));
        assertEquals("累计借用次数（全部时间）", byId.get("metricBorrowsCaption").getAttribute("text"));
        assertEquals("累计故障次数（全部时间）", byId.get("metricFaultsCaption").getAttribute("text"));
        String scope = byId.get("scopeNote").getAttribute("text");
        assertTrue(scope.contains("当前库存快照"), scope);
        assertTrue(scope.contains("随所选范围变化"), scope);
        String allText = descendantText(root);
        assertTrue(allText.contains("器材类别占比（当前库存快照）"));
        assertTrue(allText.contains("器材状态占比（当前库存快照）"));
        assertTrue(allText.contains("加载失败不代表数据为 0"));
        assertFalse(allText.contains("近30天占比"));
    }

    @Test
    void moduleStylesheetCoversErrorLoadingAndStaleStates() throws Exception {
        try (InputStream stream = StatisticsViewFxmlTest.class.getResourceAsStream("/styles/stats-ux.css")) {
            assertNotNull(stream, "stats-ux.css must be on the test classpath");
            String css = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            for (String selector : List.of(".stats-scope-note", ".stats-loading-pane", ".stats-loading-text",
                    ".stats-error-pane", ".stats-error-title", ".stats-error-detail", ".stats-error-hint",
                    ".stats-stale-banner", ".stats-stale-text", ".stats-feedback-error")) {
                assertTrue(css.contains(selector), "missing stylesheet selector " + selector);
            }
        }
    }

    private static Document document() throws Exception {
        try (InputStream stream = StatisticsViewFxmlTest.class.getResourceAsStream("/views/statistics.fxml")) {
            assertNotNull(stream, "statistics.fxml must be on the test classpath");
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(stream);
        }
    }

    private static Map<String, Element> byId(Document document) {
        Map<String, Element> rows = new LinkedHashMap<>();
        NodeList nodes = document.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            String id = element.getAttributeNS(FX_NS, "id");
            if (!id.isEmpty()) {
                assertNull(rows.put(id, element), "duplicate fx:id=" + id);
            }
        }
        return rows;
    }

    private static String descendantText(Element element) {
        StringBuilder text = new StringBuilder(" ").append(element.getAttribute("text"));
        NodeList labels = element.getElementsByTagName("Label");
        for (int i = 0; i < labels.getLength(); i++) {
            text.append(' ').append(((Element) labels.item(i)).getAttribute("text"));
        }
        return text.toString();
    }
}
