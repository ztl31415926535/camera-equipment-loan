package cn.edu.camera.booking.integration;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.booking.EquipmentOption;
import cn.edu.camera.common.TimeWindow;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javafx.beans.value.ObservableValue;
import javafx.scene.Node;

/**
 * Team integration contract. Register implementations with Java ServiceLoader.
 * Creation, callbacks and close run on FX thread; implementations must put SQL
 * on background workers and detach listeners/ignore late results on close.
 */
public interface StudentFeatureProvider {
    enum Kind { DETAILS, CALENDAR, RANKING, KIT }
    Kind kind();
    Feature create(Context context);

    record Context(UserSession student, ObservableValue<EquipmentOption> equipment,
                   ObservableValue<TimeWindow> timeWindow, LongConsumer selectEquipment,
                   Consumer<TimeWindow> selectTime, Consumer<String> onSubmitted) {}

    interface Feature extends AutoCloseable {
        Node view();
        default void reset() {}
        @Override default void close() {}
    }
}
