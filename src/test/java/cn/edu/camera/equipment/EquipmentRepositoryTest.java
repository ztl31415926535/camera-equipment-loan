package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EquipmentRepositoryTest {

    @Test
    void likePatternWrapsPlainKeyword() {
        assertEquals("%相机%", EquipmentRepository.likePattern("相机"));
    }

    @Test
    void likePatternEscapesSqlWildcards() {
        assertEquals("%CAM\\_01\\%%", EquipmentRepository.likePattern("CAM_01%"));
        assertEquals("%a\\\\b%", EquipmentRepository.likePattern("a\\b"));
    }
}
