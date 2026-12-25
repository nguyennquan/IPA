package com.nguyennquan.rr2autofarmer.settings

import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion

val DefenseMetric.label: String
    get() = when (this) {
        DefenseMetric.UNCONFIRMED -> "Chưa chọn"
        DefenseMetric.OPPONENT_TROPHIES -> "Cup của đối thủ"
        DefenseMetric.TROPHY_GAIN -> "Cup nhận được khi thắng"
        DefenseMetric.CUSTOM_REGION -> "Vùng tự vẽ ở màn hình Căn chỉnh"
    }

val DefenseMetric.explanation: String
    get() = when (this) {
        DefenseMetric.UNCONFIRMED -> "App chỉ đọc và ghi nhật ký, không tấn công thật."
        DefenseMetric.OPPONENT_TROPHIES -> "Con số cạnh biểu tượng cúp, ngay dưới tên đối thủ."
        DefenseMetric.TROPHY_GAIN -> "Con số cạnh biểu tượng cúp trong hàng phần thưởng tối đa."
        DefenseMetric.CUSTOM_REGION -> "Dùng khi bản game của bạn hiện chỉ số phòng thủ ở chỗ khác."
    }

val PerformanceMode.label: String
    get() = when (this) {
        PerformanceMode.BATTERY_SAVER -> "Tiết kiệm pin"
        PerformanceMode.BALANCED -> "Cân bằng"
        PerformanceMode.HIGH_PERFORMANCE -> "Hiệu suất cao"
    }

val ChestOrder.label: String
    get() = when (this) {
        ChestOrder.LEFT_TO_RIGHT -> "Từ trái sang phải"
        ChestOrder.RIGHT_TO_LEFT -> "Từ phải sang trái"
        ChestOrder.CENTER_FIRST -> "Từ giữa ra"
        ChestOrder.RANDOM -> "Ngẫu nhiên"
    }

val ItemAction.label: String
    get() = when (this) {
        ItemAction.KEEP -> "Giữ lại"
        ItemAction.SELL -> "Bán lấy vàng"
    }

val CalibrationRegion.label: String
    get() = when (this) {
        CalibrationRegion.DEFENSE_CUP -> "Chỉ số phòng thủ"
        CalibrationRegion.ATTACK -> "Nút tấn công"
        CalibrationRegion.NEXT_OPPONENT -> "Nút đối thủ khác"
        CalibrationRegion.SEARCH -> "Nút trận chiến ở lâu đài"
        CalibrationRegion.HERO_POSITION -> "Vị trí hero"
        CalibrationRegion.HERO_HEALTH -> "Thanh máu hero"
        CalibrationRegion.TROOP_SLOT_1 -> "Ô quân 1"
        CalibrationRegion.TROOP_SLOT_2 -> "Ô quân 2"
        CalibrationRegion.TROOP_SLOT_3 -> "Ô quân 3"
        CalibrationRegion.SPELL_SLOT_1 -> "Ô phép 1"
        CalibrationRegion.SPELL_SLOT_2 -> "Ô phép 2"
        CalibrationRegion.SPELL_SLOT_3 -> "Ô phép 3"
        CalibrationRegion.BATTLE_TIMER -> "Đồng hồ trận"
        CalibrationRegion.VICTORY -> "Chữ báo thắng"
        CalibrationRegion.DEFEAT -> "Chữ báo thua"
        CalibrationRegion.CONTINUE -> "Nút tiếp tục"
        CalibrationRegion.COLLECT -> "Nút nhận thưởng"
        CalibrationRegion.CHEST -> "Rương"
        CalibrationRegion.GEMS -> "Số đá quý"
        CalibrationRegion.PEARLS -> "Số ngọc tím"
        CalibrationRegion.FOOD -> "Số thức ăn"
        CalibrationRegion.GOLD -> "Số vàng"
    }
