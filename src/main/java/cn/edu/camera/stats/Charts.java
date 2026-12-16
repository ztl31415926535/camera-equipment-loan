package cn.edu.camera.stats;

import java.util.List;
import javafx.scene.chart.PieChart;

/** 可复用图表工厂：1/2 号可直接把返回节点嵌入自己的页面。 */
public final class Charts {
    private Charts() {}

    public static PieChart categoryPie(List<StatisticsService.CategorySlice> slices) {
        return pie(slices.stream().map(s -> new PieChart.Data(
                s.label() + "（" + s.count() + "）", s.count())).toList());
    }

    public static PieChart statusPie(List<StatisticsService.StatusSlice> slices) {
        return pie(slices.stream().map(s -> new PieChart.Data(
                s.label() + "（" + s.count() + "）", s.count())).toList());
    }

    private static PieChart pie(List<PieChart.Data> data) {
        PieChart chart = new PieChart();
        chart.setData(javafx.collections.FXCollections.observableArrayList(data));
        chart.getStyleClass().addAll("card", "chart-pie");
        chart.setLegendVisible(true);
        chart.setLabelsVisible(true);
        chart.setAnimated(false);
        chart.setMinHeight(240);
        chart.setPrefHeight(280);
        return chart;
    }
}
