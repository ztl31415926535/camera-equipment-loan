package cn.edu.camera.stats;

import java.util.List;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;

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

    public static BarChart<String, Number> equipmentBar(List<StatisticsService.EquipmentRank> ranks) {
        CategoryAxis x = new CategoryAxis();
        x.setLabel("器材编号");
        NumberAxis y = new NumberAxis();
        y.setLabel("借用次数");
        BarChart<String, Number> chart = new BarChart<>(x, y);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setMinHeight(240);
        chart.setPrefHeight(280);
        chart.getStyleClass().add("card");
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (StatisticsService.EquipmentRank rank : ranks) {
            series.getData().add(new XYChart.Data<>(rank.assetCode(), rank.count()));
        }
        chart.getData().add(series);
        return chart;
    }
}
