package cn.edu.camera.stats;

import java.util.ArrayList;
import java.util.List;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

/** 可复用图表工厂：1/2 号可直接把返回节点嵌入自己的页面。 */
public final class Charts {
    private static final List<Color> CATEGORY_COLORS = List.of(
            Color.web("#19788b"), Color.web("#689eb6"), Color.web("#8175a9"),
            Color.web("#c28a39"), Color.web("#467d6b"), Color.web("#b06c6b"),
            Color.web("#5a7da6"), Color.web("#98a872"));

    private Charts() {}

    public static Region categoryDonut(List<StatisticsService.CategorySlice> slices) {
        var data = new ArrayList<AnimatedDonutChart.Slice>();
        for (int i = 0; i < slices.size(); i++) {
            var slice = slices.get(i);
            data.add(new AnimatedDonutChart.Slice(slice.label(), slice.count(),
                    CATEGORY_COLORS.get(i % CATEGORY_COLORS.size())));
        }
        return new AnimatedDonutChart(data);
    }

    public static Region statusDonut(List<StatisticsService.StatusSlice> slices) {
        return new AnimatedDonutChart(slices.stream().map(slice -> {
            Color color = switch (slice.status()) {
                case AVAILABLE -> Color.web("#248770");
                case MAINTENANCE -> Color.web("#cc8c3b");
                case RETIRED -> Color.web("#657b92");
            };
            return new AnimatedDonutChart.Slice(slice.label(), slice.count(), color);
        }).toList());
    }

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
        x.setLabel("器材型号");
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
            series.getData().add(new XYChart.Data<>(rank.model(), rank.count()));
        }
        chart.getData().add(series);
        return chart;
    }
}
