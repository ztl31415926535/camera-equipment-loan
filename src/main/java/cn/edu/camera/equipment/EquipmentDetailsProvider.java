package cn.edu.camera.equipment;

import cn.edu.camera.booking.EquipmentOption;
import cn.edu.camera.booking.integration.StudentFeatureProvider;
import java.util.List;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/**
 * 学生端“查看详情”的实现：参数在后台线程读取，避免数据库查询卡住界面。
 * 注册在 META-INF/services，2 号的 BookingController 通过 ServiceLoader 发现。
 */
public final class EquipmentDetailsProvider implements StudentFeatureProvider {

    @Override
    public Kind kind() {
        return Kind.DETAILS;
    }

    @Override
    public Feature create(Context context) {
        EquipmentOption option = context.equipment() == null ? null : context.equipment().getValue();
        return new DetailFeature(option);
    }

    private static final class DetailFeature implements Feature {
        private final VBox root = new VBox(10);
        private final EquipmentOption option;
        private volatile boolean closed;

        private DetailFeature(EquipmentOption option) {
            this.option = option;
            if (option == null) {
                root.getChildren().add(new Label("请先选择一件器材。"));
                return;
            }
            Label loading = new Label("正在读取器材参数…");
            loading.setStyle("-fx-text-fill: #60758a;");
            root.getChildren().add(loading);
            Thread worker = new Thread(this::load, "equipment-details");
            worker.setDaemon(true);
            worker.start();
        }

        private void load() {
            List<EquipmentSpec> specs = List.of();
            boolean definitionsInitialized = false;
            String error = null;
            try {
                EquipmentSpecRepository repository = new EquipmentSpecRepository();
                specs = repository.findFor(option.id());
                definitionsInitialized = !repository.definitions().isEmpty();
            } catch (Exception exception) {
                error = EquipmentDetailView.describeSpecError(exception);
            }
            List<EquipmentSpec> loaded = specs;
            boolean initialized = definitionsInitialized;
            String failure = error;
            Platform.runLater(() -> {
                if (closed) {
                    return;
                }
                root.getChildren().setAll(EquipmentDetailView.create(
                        option, loaded, failure, initialized));
            });
        }

        @Override
        public Node view() {
            return root;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
