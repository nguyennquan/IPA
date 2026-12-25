package com.nguyennquan.rr2autofarmer.ocr

/**
 * Nhãn UI dùng để nhận ra màn hình, tiếng Anh và tiếng Việt, đối chiếu với bảng ngôn ngữ của bản 12.11.0.
 *
 * Câu dài chỉ giữ một đoạn đặc trưng vì game tự ngắt dòng. Có những nhãn khác nghĩa nhưng cùng chữ
 * (ví dụ "Thử lại" và "Thử lại!"); khi đó mọi nghĩa đều được báo và [ScreenClassifier] chọn theo ngữ cảnh.
 */
enum class GameText(vararg val variants: String, val sentence: Boolean = false) {
    // Đối thủ
    NEW_ENEMY("NEW ENEMY", "Kẻ thù mới"),
    ATTACK("ATTACK!", "Tấn công!"),
    MAXIMUM_REWARD("MAXIMUM REWARD:", "Phần thưởng Tối đa:"),
    NO_OPPONENT("Failed to find an opponent", "Thất bại khi tìm đối thủ", sentence = true),
    OPPONENT_ONLINE("opponent is currently online", "hiện đang trực tuyến", sentence = true),
    TOO_MANY_RAIDS("Too many raids!", "Quá nhiều cuộc tấn công!", sentence = true),
    OPPONENT_INACTIVE("This player is inactive", "Người chơi này không hoạt động", sentence = true),

    // Trận đấu
    RESURRECT("RESURRECT", "Hồi sinh"),
    RETREAT("RETREAT", "Rút lui"),
    BATTLE_PAUSED("Battle paused", "Trận đấu bị tạm dừng"),
    RECONNECTING("Please wait. Reconnecting", "Xin đợi. Đang kết nối lại", sentence = true),
    DEFEAT("DEFEAT!", "Thất bại!"),
    SIEGE("SIEGE!", "Bao vây!"),
    RAID("RAID!", "Tấn công!"),
    VICTORY("VICTORY!", "Chiến thắng!"),

    // Phần thưởng
    CONTINUE("CONTINUE", "Tiếp tục"),
    TAP_TO_CONTINUE("Tap to continue", "Chạm để tiếp tục"),
    COLLECT("COLLECT", "Thu thập"),
    COLLECT_UPGRADE("COLLECT UPGRADE", "Thu thập Nâng cấp"),
    CLAIM("Claim", "Nhận"),
    CHAMBER_TITLE("Chamber of Fortune", "Phòng Vận may"),
    CHAMBER_HINT("chests that contain a nice surprise", "cái rương có chứa một điều bất ngờ", sentence = true),
    TRAP_MESSAGE("Better luck next time", "Thua keo này ta bày keo khác", sentence = true),
    TRY_AGAIN("TRY AGAIN!", "Thử lại!"),
    GIVE_UP("GIVE UP", "Bỏ cuộc"),
    NEW_ITEM("NEW ITEM", "Đồ vật Mới"),
    GET_IT("GET IT", "Lấy cái đó"),
    SELL("SELL", "Bán"),
    MELT_DOWN("MELT DOWN", "Nung chảy"),
    LEVEL_UP("LEVEL UP!", "Lên cấp!"),
    REWARDS_UNLOCKED("Rewards Unlocked", "Đã mở khóa phần thưởng"),

    // Máy chủ
    CONNECTING("Connecting", "Đang kết nối"),
    RECONNECTING_SHORT("reconnecting", "đang kết nối lại"),
    RETRYING_IN("Retrying in", "Thử lại trong"),
    LOADING("Loading", "Đang tải"),
    DOWNLOADING("Downloading", "Đang tải xuống"),
    CONNECTION_LOST("Connection lost", "Mất kết nối"),
    CONNECT_FAILED(
        "Could not establish connection", "Không thể thiết lập kết nối", "Cannot connect to server", "Unable to connect to server", "Không thể kết nối với máy chủ",
        "check your internet connection", "kiểm tra kết nối internet của bạn", sentence = true,
    ),
    OTHER_DEVICE("connected with another device", "kết nối với một thiết bị khác", sentence = true),
    RETRY("RETRY", "Thử lại"),
    MAINTENANCE("be back soon", "sẽ sớm quay lại", "Maintenance break", "Nghỉ để bảo trì", sentence = true),
    SHOP_MAINTENANCE("Shop maintenance", "Bảo trì cửa hàng", sentence = true),
    BANNED("account has been banned", "bạn đã bị cấm", sentence = true),
    UPDATE_AVAILABLE("brand new update", "bản cập nhật mới", sentence = true),
    FORCED_BREAK("Break Time!", "Đã đến giờ giải lao!"),
    ERROR_TRY_AGAIN("Error - please try again", "Lỗi - vui lòng thử lại", sentence = true),

    // Cần người dùng tự quyết định
    TERMS("have read and agree with", "đã đọc và đồng ý với", sentence = true),
    DOWNLOAD_REQUIRED("Download Required", "Cần tải xuống"),
    ENTER_NAME("Crown me!", "Hãy trao vương miện cho tôi!"),
    SIGN_IN_CHOICE("DON'T SIGN IN", "KHÔNG ĐĂNG NHẬP"),
    SESSION_EXPIRED("Session expired", "Phiên đăng nhập đã hết hạn", sentence = true),

    // Mua bán và quảng cáo
    NOT_ENOUGH_FOOD("Not enough Food?", "Không đủ Lương thực?"),
    SILO_TOO_SMALL("Silo too small", "Kho lương thực quá nhỏ", sentence = true),
    GET_FOOD("GET FOOD", "Lấy Lương thực"),
    GET_GOLD("Get Gold", "Lấy Vàng"),
    GET_GEMS("GET GEMS", "Lấy Đá quý"),
    BUY("BUY", "Mua"),
    WATCH_VIDEO("WATCH VIDEO", "Xem video"),
    SPECIAL_OFFER("Special offer!", "Khuyến mại đặc biệt!"),
    LIMITED_OFFERS("Limited Offers", "Ưu đãi Có hạn"),
    DAILY_REWARDS("Daily Rewards", "Phần thưởng Hằng ngày"),
    DAILY_GEMS("Daily Gems", "Đá quý Hằng ngày"),
    RATE_GAME("Rate Royal Revolt", "Xếp hạng Royal Revolt"),
    SHOP("Shop", "Cửa hàng"),

    // Nút chung
    YES("YES", "Có"),
    NO("NO", "Không"),
    OK("OK"),
    TAKE_ME_BACK("Take me back!", "Hãy đưa tôi trở lại!"),
    CANCEL("CANCEL", "Hủy"),
    CLOSE("CLOSE", "Đóng"),
    BACK("Back", "Quay lại"),
}
