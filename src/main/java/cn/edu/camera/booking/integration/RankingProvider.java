package cn.edu.camera.booking.integration;

import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.stats.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class RankingProvider implements StudentFeatureProvider {
    public Kind kind(){return Kind.RANKING;}
    public Feature create(Context context){return new RankingFeature(context);}
    private static final class RankingFeature implements Feature {
        private final LeaderboardView ranking=new LeaderboardView();
        private final CheckBox recent=new CheckBox("最近30天");
        private final Button refresh=new Button("刷新榜单");
        private final Label message=new Label();
        private final VBox view=new VBox(10,new HBox(12,recent,refresh),message,ranking);
        private boolean closed;
        private int version;
        RankingFeature(Context context){
            view.getStylesheets().add(getClass().getResource("/styles/upgrade.css").toExternalForm());
            ranking.selectedRowProperty().addListener((o,a,b)->{if(!closed && b!=null)context.selectEquipment().accept(b.equipment().equipmentId());});
            refresh.setOnAction(e->reload()); recent.setOnAction(e->reload()); reload();
        }
        private void reload(){
            int request=++version; boolean last30=recent.isSelected();
            message.setText("正在加载实际借用排行…");
            BackgroundTasks.run("student-ranking",()->new StatisticsService().load(last30).topEquipment(),rows->{
                if(closed || request!=version)return;
                ranking.setItems(rows);message.setText("按实际领用次数排序，点击器材可定位到预约列表。");
            },error->{if(!closed && request==version)message.setText("榜单加载失败，请刷新重试。");});
        }
        public Node view(){return view;}
        public void close(){closed=true;version++;}
    }
}
