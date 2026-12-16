package cn.edu.camera.booking.integration;

import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.stats.EquipmentRankingChart;
import cn.edu.camera.stats.RankingDetailsDialog;
import cn.edu.camera.stats.StatisticsService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class RankingProvider implements StudentFeatureProvider {
    public Kind kind(){return Kind.RANKING;}
    public Feature create(Context context){return new RankingFeature(context);}
    private static final class RankingFeature implements Feature {
        private final EquipmentRankingChart ranking=new EquipmentRankingChart();
        private final CheckBox recent=new CheckBox("最近30天");
        private final Button refresh=new Button("刷新榜单");
        private final Label message=new Label();
        private final VBox view=new VBox(10,new HBox(12,recent,refresh),message,ranking);
        private boolean closed;
        private int version;
        RankingFeature(Context context){
            view.getStylesheets().add(getClass().getResource("/styles/upgrade.css").toExternalForm());
            message.visibleProperty().bind(message.textProperty().isNotEmpty());
            message.managedProperty().bind(message.visibleProperty());
            ranking.setOnOpenBooking(rank -> {
                if (closed) return;
                long id = rank.equipmentId();
                if (id == 0) { message.setText("该型号暂无可借器材。"); return; }
                message.setText("");
                context.selectEquipment().accept(id);
            });
            ranking.setOnOpenDetails(rank -> {
                if (!closed && ranking.getScene() != null) {
                    RankingDetailsDialog.show(ranking.getScene().getWindow(), rank, context.student());
                }
            });
            refresh.setOnAction(e -> reload(true));
            recent.setOnAction(e -> reload(false));
            reload(false);
        }
        private void reload(boolean replay){
            int request=++version; boolean last30=recent.isSelected();
            message.setText("加载中…");
            BackgroundTasks.run("student-ranking",() -> {
                try (var connection = cn.edu.camera.common.Database.openConnection()) {
                    return new StatisticsService().topEquipment(connection,
                            last30 ? java.time.LocalDateTime.now().minusDays(30) : null);
                }
            },rows->{
                if(closed || request!=version)return;
                ranking.setItems(rows, replay);message.setText("");
            },error->{if(!closed && request==version)message.setText("榜单加载失败，请刷新重试。");});
        }
        public Node view(){return view;}
        public void close(){closed=true;version++;}
    }
}
