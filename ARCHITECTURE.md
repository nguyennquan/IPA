# Kiến trúc

## Tổng quan

```mermaid
flowchart LR
    subgraph app["app (Android)"]
        UI["Compose UI, MVVM"]
        SM["SessionManager"]
        CAP["ScreenCaptureManager<br/>MediaProjection"]
        ACC["AccessibilityGestureService<br/>GestureDispatcher"]
        OVL["FloatingOverlay"]
        DATA["DataStore, Room"]
    end
    subgraph vision["vision (OpenCV)"]
        IRE["ImageRecognitionEngine"]
    end
    subgraph core["core (Kotlin thuần)"]
        ENG["AutomationEngine<br/>GameStateMachine"]
        SAFE["SafetyManager"]
    end
    UI --> SM
    OVL --> SM
    SM --> ENG
    CAP -- khung hình --> IRE
    IRE -- ScreenObservation --> ENG
    ENG -- xin phép từng cú chạm --> SAFE
    ENG -- Gesture --> ACC
    ENG -- số liệu, nhật ký --> DATA
```

| Module | Nội dung | Vì sao tách |
|---|---|---|
| `:core` | Máy trạng thái, luật chọn đối thủ, điều khiển trận, rương, an toàn, khôi phục, thống kê, cấu hình | Kotlin thuần, không biết Android. Toàn bộ quyết định test được trên JVM trong vài giây |
| `:vision` | Nhận diện màn hình, template matching, OCR số, đọc asset của game | Chỉ phụ thuộc OpenCV, nên test trên JVM bằng đúng code chạy trên điện thoại |
| `:app` | Màn hình, dịch vụ, quyền, lưu trữ | Phần gắn với Android |
| `:simulator` | Game giả lập để kiểm thử, không nằm trong APK phát hành | Cho phép chạy trọn vòng farm trên emulator mà không cần game thật |

Nguyên tắc xuyên suốt: **nhận diện chỉ mô tả, quyết định chỉ quyết định, thao tác chỉ thao tác.** Module `:vision` không biết app đang ở bước nào; engine không biết ảnh đến từ đâu; dịch vụ Trợ năng không biết vì sao nó phải chạm.

## Một bước của vòng lặp

`AutomationEngine` chạy trong một coroutine duy nhất, nên không bao giờ có hai cử chỉ chồng nhau. Mỗi bước:

1. Hỏi tình trạng máy: quyền, pin, nhiệt độ, khóa màn hình, app đang ở trước (`SafetyManager.checkDevice`).
2. Lấy khung hình mới nhất và nhận diện, chỉ đọc những vùng mà trạng thái hiện tại cần (`ObservationRequest`).
3. Handler của trạng thái hiện tại quyết định bước tiếp theo.
4. Nếu bước đó là một cú chạm, `SafetyManager.authorizeTap` duyệt. Bị từ chối thì không chạm.
5. Kiểm tra lại tình trạng máy ngay trước khi gửi cử chỉ.
6. Đặt ngón tay xuống, giữ yên, rồi nhìn lại bằng một khung hình mới (`ScreenObserver.stillThere`). Chỗ định chạm không đổi thì nhấc tay tại chỗ. Đã đổi thì trượt ra ngoài mới nhấc, và game không tính là đã bấm.

Khi game không còn ở trước, app chờ tối đa hai giây rồi mới tạm dừng, vì Android có lúc chưa biết cửa sổ nào ở trước. Trong hai giây đó không có cú chạm nào. Lý do tạm dừng ghi rõ thứ gì đang che game, và mức pin được đọc lại ngay lúc đó: thứ đang che có thể chính là cảnh báo pin yếu của hệ thống, khi ấy lý do đúng phải là pin.

Lệnh Tạm dừng, Dừng cắt ngang bước đang chạy. Riêng một lượt nhìn thì không ngắt giữa chừng được: phiên đã dừng thì kết quả của lượt đó bị bỏ, không dẫn tới cú chạm nào (`unlessStopped`). Dừng khẩn cấp hủy cử chỉ trước, dừng vòng lặp sau. Ngón tay đã đặt xuống luôn được nhấc lên, kể cả khi bước bị cắt ngang.

## Máy trạng thái

33 trạng thái, định nghĩa trong [GameState.kt](core/src/main/kotlin/com/nguyennquan/rr2autofarmer/automation/GameState.kt). Mỗi trạng thái có thời hạn, số lần thử tối đa, và danh sách trạng thái được phép đi tới. Đi sai danh sách là lỗi lập trình và làm phiên dừng, không bị bỏ qua.

```mermaid
stateDiagram-v2
    [*] --> INITIALIZING
    INITIALIZING --> CHECK_PERMISSIONS
    CHECK_PERMISSIONS --> LAUNCH_GAME
    LAUNCH_GAME --> WAIT_LOADING
    WAIT_LOADING --> MAIN_MENU
    MAIN_MENU --> CHECK_RESOURCES
    CHECK_RESOURCES --> OPEN_BATTLE_MENU
    OPEN_BATTLE_MENU --> SEARCH_OPPONENT
    SEARCH_OPPONENT --> READ_OPPONENT_STATS
    READ_OPPONENT_STATS --> VALIDATE_OPPONENT
    VALIDATE_OPPONENT --> SKIP_OPPONENT: ngoài khoảng
    VALIDATE_OPPONENT --> READ_OPPONENT_STATS: chưa chắc
    SKIP_OPPONENT --> SEARCH_OPPONENT
    VALIDATE_OPPONENT --> START_BATTLE: trong khoảng
    START_BATTLE --> WAIT_BATTLE_LOADING
    WAIT_BATTLE_LOADING --> IN_BATTLE
    IN_BATTLE --> BATTLE_FINISHED
    BATTLE_FINISHED --> VICTORY
    BATTLE_FINISHED --> DEFEAT
    VICTORY --> CLAIM_REWARD
    DEFEAT --> CLAIM_REWARD
    CLAIM_REWARD --> OPEN_CHEST
    OPEN_CHEST --> COLLECT_ITEMS
    COLLECT_ITEMS --> UPDATE_STATISTICS
    UPDATE_STATISTICS --> RETURN_TO_MENU
    RETURN_TO_MENU --> MAIN_MENU
```

Sơ đồ chỉ vẽ đường đi bình thường. Trong trận, `IN_BATTLE` đi qua `CHECK_HERO_HEALTH`, `USE_SPELL`, `SUMMON_TROOPS`, `MOVE_HERO` ở mỗi nhịp rồi quay về. Từ mọi trạng thái đang chạy đều có đường tới `RECOVERY`, `PAUSED`, `STOPPED` và `ERROR`.

Điểm quan trọng nhất: **`START_BATTLE` chỉ có một đường vào, từ `VALIDATE_OPPONENT`.** Sau khi khôi phục hoặc tiếp tục, app nhìn màn hình để biết mình ở đâu, nhưng không bao giờ được "nhận ra" mình đang ở bước tấn công.

Thống kê không dựa vào đường đi bình thường. Rương được cộng ngay lúc biết nó đã mở, và vòng được khép ở mọi đường dẫn về lâu đài: chỉ cần một hộp quảng cáo che lâu đài là app đã đi qua `RECOVERY` thay vì `UPDATE_STATISTICS`.

## Chọn đối thủ

1. `OpponentReader` đọc con số bằng hai cách độc lập: OCR (ML Kit) và so khớp từng chữ số với font của chính game (`DigitReader`). Khi hai cách chưa khớp, `NumberReader` phóng to riêng con số đó cho OCR đọc lại một lần. Vẫn khác nhau thì độ tin cậy bị hạ xuống dưới mọi ngưỡng cho phép.
2. Cup của đối thủ là số cạnh chiếc cúp ngay trên nhãn phần thưởng. Cup của chính người chơi ở lâu đài phía sau cũng dùng hình chiếc cúp đó nhưng lớn hơn, nên bị loại theo cỡ. Không thấy chiếc cúp ở hàng tên thì coi như chưa đọc được, và nếu cửa sổ nổi đang nằm ở khoảng đó thì nó phải tránh đi.
3. `OpponentValidator` chỉ kết luận khi nhiều khung hình khác nhau (mặc định 3) cùng cho một số.
4. Kết luận có đúng ba loại: đánh, bỏ qua, đọc lại. Đọc lại quá số lần cho phép thì bỏ qua.

Không có đường nào biến "không đọc được" thành 0: kiểu dữ liệu của lần đọc là `Int?`, và `null` không bao giờ được so với khoảng cup.

## Các lớp an toàn khi chạm

`SafetyManager` là danh sách cho phép, không phải danh sách cấm. Một nút chỉ được nhấn khi có trong danh sách, đúng trạng thái, đúng màn hình, đúng loại chi phí, đủ tin cậy và đang sáng.

- Giá bằng đá quý hoặc tiền thật: luôn bị từ chối.
- Giá không đọc được: từ chối, nhìn lại vài khung hình, vẫn không đọc được thì tạm dừng.
- Nút Tấn công và nút đối thủ khác luôn có giá trong game, nên không thấy giá được coi là không đọc được, không phải miễn phí.
- Chỉ nút Tấn công được tốn thức ăn, chỉ nút đối thủ khác được tốn vàng.
- Các nút cửa hàng, hồi sinh, thử lại bằng đá quý, mua không có trong danh sách.

**Nhìn lại trước khi nhấc tay.** Từ lúc chụp khung hình tới lúc chạm có thể mất vài trăm mili giây, đủ để game hiện một hộp thoại ngay dưới ngón tay. Trong trận, hộp hồi sinh bằng đá quý có thể nằm đè lên ô quân. Game chỉ tính một cú bấm khi ngón tay nhấc lên trong lúc còn nằm trên nút, nên app đặt tay xuống trước, chờ ít nhất 150 ms để hộp thoại nào vừa mở cũng đã hiện rõ, rồi `AnchorGuard` so lại hình của nút (trong trận là nút tạm dừng) với lần nhận diện. Hình phải đúng chỗ, đúng nét và đúng độ sáng: hộp thoại nào của game cũng làm phần phía sau tối đi một nửa. Không khớp thì app rút tay ra và nhận diện lại từ đầu.

Bốn thiết lập `AllowPremiumCurrencySpending`, `AllowPaidChest`, `AllowPaidRevive`, `AllowInAppPurchase` là getter trả về `false`, không nằm trong constructor, nên cả file cấu hình nhập từ ngoài cũng không bật được.

## Nhận diện

1. `GameAssetLoader` đọc biểu tượng và font từ bản game đang cài, chỉ đọc. App không kèm asset nào của game.
2. `GameUiScale` tính trước cỡ biểu tượng theo độ phân giải, cùng công thức với game, nên không phải dò nhiều tỷ lệ.
3. `TemplateMatcher` so khớp có mask, từ thô đến tinh. Điểm khớp do `Stencil` tính, bằng TM_CCOEFF_NORMED có mask của OpenCV (test cho sai khác dưới 0,0003) nhưng không đi qua biến đổi Fourier, nên nhanh hơn nhiều với biểu tượng nhỏ.
4. Biểu tượng tiền là ảnh động, nên `GameAssetLoader` gộp mọi khung hình thành một mẫu: màu trung bình, trên phần mà khung hình nào cũng có.
5. `TextScale` chọn cỡ ảnh đưa vào OCR theo đơn vị giao diện của game, để chữ nhỏ nhất vẫn đủ lớn ở mọi độ phân giải.
6. `LabelFinder` tìm nhãn tiếng Anh và tiếng Việt trong kết quả OCR, chịu được lỗi nhỏ.
7. `ScreenClassifier` kết hợp chữ và biểu tượng thành một trong các loại màn hình, kèm độ tin cậy.
8. Vùng bị cửa sổ nổi che được đánh dấu là không nhìn thấy, không đoán. Con số nào bị cửa sổ chạm vào, hoặc nằm sát nó, thì coi như chưa đọc được: "1250" mất chữ số cuối trông y hệt "125", và cả hai cách đọc số đều sẽ đồng ý là 125. Giá bị che là "chưa rõ giá", không phải "không mất tiền". Tên đối thủ bị che một nửa thì không dùng để phân biệt đối thủ. Chỗ cửa sổ vừa rời đi còn được coi là bị che thêm 0,4 giây, vì ảnh chụp có thể vẫn hiện nó ở chỗ cũ, hoặc còn to như lúc mở rộng.

`Mat` tạm nằm trong `matScope` và được giải phóng ngay cả khi có exception.

## Điều khiển trận

Game không có auto battle, và app không có bản đồ. Điều app biết, đọc từ mã của game, là camera luôn giữ hero ở giữa màn hình và xoay sao cho đường tới cổng thành chạy chếch lên bên phải. Chi tiết nằm ở mục "Trận đấu" của [GAME_COMPATIBILITY.md](GAME_COMPATIBILITY.md).

- **Một hướng chính.** `HeroController` giữ hướng 40° và để tường hai bên đường nắn hero ở các khúc cua.
- **Mặt đất là phản hồi.** Hero luôn ở giữa màn hình và quân lính đi cùng hero, nên thứ nổi bật nhất trong ảnh gần như đứng yên kể cả khi cả đội đang chạy. Vì vậy `CameraMotionEstimator` hỏi câu khác: phần mặt đất có hoa văn còn **y nguyên tại chỗ** hay không. Từ 15% trở lên là hero đang đứng. Hoa văn mặt đất lặp lại theo từng ô đường, nên phải y nguyên so với cả hai ảnh trước đó mới tính. Quãng trôi chỉ được đo khi hai ảnh cách nhau không quá 0,7 giây.
- **Hướng chính phải tự chứng tỏ.** Đầu trận mà hero không rời được chỗ xuất phát thì app thử ngay các hướng khác, và hướng nào thật sự dẫn hero đi được sẽ thay cho hướng chính. Đã chứng tỏ rồi thì app kiên nhẫn hơn, vì hero đứng lại thường là đang phá vật chắn.
- **Quân và phép.** `TroopController` và `SpellController` chỉ chọn ô đang sáng và giãn dần nhịp nhấn khi ô không phản ứng. Phép được giữ lại cho lúc đang đánh: máu hero tụt, hoặc hero bị chặn lại.
- **Mỗi nhịp là một cử chỉ.** Một ngón đặt xuống cạnh hero, kéo ra xa rồi giữ ở đó; thêm nhiều nhất một ngón nhấn ô phép hoặc ô quân, ưu tiên phép. Cú kéo đúng cho cả hai kiểu điều khiển của game: "Cổ điển" đi về phía ngón tay, "Cần" đi theo hướng kéo. Máy nhìn càng chậm thì ngón tay giữ càng lâu, để hero không đứng chờ giữa hai nhịp.

## Ghi màn hình và cử chỉ

- `ScreenCaptureManager` giữ đúng một khung hình mới nhất. Cạnh ngắn bị giới hạn ở 1080 pixel để tiết kiệm bộ nhớ.
- `LatestPicture` lấy mọi ảnh ra khỏi `ImageReader` ngay khi chúng tới, kể cả lúc chưa ai cần. Chỉ cần sót một ảnh trong hàng đợi là các ảnh sau thay thế nó trong im lặng: `ImageReader` không báo thêm lần nào, và lần ghi hình đó không còn cho khung hình mới.
- Một lần ghi hình chưa từng cho khung hình nào thì lệnh kế tiếp của người dùng bỏ nó và xin lần mới.
- Nơi ghi hình được tạo một lần cho cả phiên, luôn nằm ngang như game, dù người dùng thường bấm Bắt đầu lúc máy còn đứng dọc. Trước đây nơi ghi đổi cỡ theo màn hình, và trên emulator Android 14 app không nhận ra game nữa sau khi máy xoay.
- `CaptureGeometry` tính phần nào của ảnh là màn hình lúc này (Android giữ đúng tỷ lệ và đặt vào giữa), và đổi tọa độ khung hình sang tọa độ màn hình.
- `FarmForegroundService` có kiểu `mediaProjection`. Mỗi lần bắt đầu cần một lần đồng ý mới của người dùng.
- `CaptureConsentActivity` hỏi lại khi Android dựng lại màn hình trong lúc đang hỏi. Hộp thoại của Android 13 không khai báo `configChanges`; bản cũ của nó khi bị hủy sẽ đóng luôn bản mới, và app nhận được câu trả lời "không" mà người dùng chưa hề bấm.
- `FloatingOverlay` là cửa sổ kiểu `TYPE_ACCESSIBILITY_OVERLAY` thuộc dịch vụ Trợ năng. Khi app sắp chạm vào chỗ cửa sổ đang nằm, cửa sổ tự dời đi trước. Chỗ nằm ban đầu ở giữa mép trái, giữa thanh tài nguyên và các ô quân của game, bên trong phần màn hình không bị camera khoét mất.
- Khi không nhận ra màn hình, không đọc được số hoặc giá, và khi trận bắt đầu, engine gọi `ScreenObserver.clearView()` để cửa sổ nổi thu nhỏ và về chỗ ban đầu, rồi mới nhìn lại và mới tính là lỗi. Nếu biết chắc cửa sổ đang che thứ gì (`ScreenObservation.mustSee`), như một con số, một cái giá hay một cái rương đã khoanh vùng, app đưa vùng đó vào `clearView` để cửa sổ sang chỗ gần nhất không che nó.
- Người dùng vừa chạm vào cửa sổ thì nó đứng yên thêm 8 giây. Trong lúc đó engine chờ, không tính là lỗi, nhưng không chờ quá 12 giây: sau đó con số bị che được xử lý như con số không đọc được.
- Về tới lâu đài, `ResourceTracker` coi mọi số dư là cũ cho tới khi đọc lại được trong chính lần đó. Nếu chỉ dùng số đã nhớ thì ngọc tím vừa kiếm được không được cộng, mà cũng không ai biết là nó chưa được đọc.
- App phải biết chính xác cửa sổ nằm đâu, vì chữ nằm dưới cửa sổ bị bỏ qua. Từ Android 11, cửa sổ xin hệ thống đừng tự nhường chỗ cho thanh nào (`fitInsetsTypes = 0`), nên nó nằm đúng tọa độ đã xin và app dùng thẳng tọa độ đó. Không hỏi lại `View`: khi cửa sổ vừa hiện đã phải dời, Android 13 trở lên có lúc gửi muộn vị trí cũ và không sửa lại.
- Khi thu nhỏ, cửa sổ có cỡ cố định và ô dừng khẩn cấp luôn ở một chỗ, dù tên trạng thái dài ngắn khác nhau. Lý do tự dừng và lời báo sắp mở lại game cũng hiện ngay ở cỡ này, vì chính app hay thu nhỏ cửa sổ lúc gặp chuyện. Ô dừng khẩn cấp tác dụng ngay khi ngón tay chạm xuống. Cửa sổ có cờ `FLAG_SPLIT_TOUCH`; thiếu nó thì Android bỏ cú bấm của người dùng trong lúc một ngón khác đang tì lên game.
- Khi một cử chỉ mới bắt đầu, Android (ít nhất tới bản 14) hủy mọi ngón tay đang đặt trên màn hình, kể cả ngón của người dùng đang nhấn Dừng. Vì vậy `GestureDispatcher` chờ người dùng bấm xong trong cửa sổ nổi rồi mới chạm vào game. Nếu hai bên vẫn trùng đúng một lúc, cửa sổ nổi tự hoàn tất cú bấm của người dùng.
- Chiều ngược lại, khi ngón tay thật của người dùng chạm xuống giữa lúc app đang tì tay: tới Android 15, hệ thống tự hủy cử chỉ của app. Từ Android 16 thì không (`MotionEventInjector.onMotionEvent` chỉ còn chuyển tiếp sự kiện), nên lúc nhìn lại trước khi nhấc tay, `GestureDispatcher` hỏi thêm cửa sổ nổi có đang được bấm không. Có thì app rút tay, không nhấn nút của game.
- Ngón tay do phần mềm đặt, như khi điều khiển điện thoại từ máy tính, thì bản Android nào cũng không hủy cử chỉ đang chạy của app, mà có lúc chuyển phần sau của cử chỉ đó cho chính cửa sổ nổi. Cửa sổ nhận ra cử chỉ của app bằng hai dấu hiệu: mỗi cú nhấn có một thời điểm đặt xuống riêng (`MotionEvent.downTime`), và Android 13, 14 đánh dấu sự kiện do dịch vụ Trợ năng gửi. Phải có dấu thứ hai, vì khi app đang tì hai ngón, Android 14 tách một ngón ra và gán cho nó thời điểm của cú nhấn có sẵn. Nhận ra rồi thì cửa sổ không để cử chỉ đó kéo mình đi, và hoàn tất cú bấm của người dùng tại chỗ.

## Kiểm tra nhận diện

`ScreenProbe` là vòng lặp chỉ nhìn, không có đường nào tới cử chỉ. Nó chỉ nhìn khi game đã ở trước trong hai lần kiểm tra liên tiếp, để không đọc nhầm chính màn hình của app. Một cái rương bị cửa sổ nổi che thì nó dời cửa sổ như engine làm.

## Mất kết nối

`RecoveryManager` chỉ bấm nút thử lại của game, mỗi lần chờ lâu gấp đôi lần trước. Giữa hai lần bấm, game báo lỗi hơn mười giây mà không vẽ nút nào; app chờ tới 45 giây rồi mới tạm dừng. Nhịp chờ chỉ về lại như đầu khi vòng farm đã chạy tiếp được. Thử mãi không vào thì lý do dừng là `SERVER_UNREACHABLE`, khác với màn hình lạ.

## Lưu trữ

| Dữ liệu | Nơi lưu |
|---|---|
| Cấu hình | DataStore, dạng JSON. File hỏng thì về mặc định an toàn (Chạy thử bật) |
| Phiên farm, nhật ký | Room |
| Bộ căn chỉnh, ảnh mẫu, ảnh chụp | Thư mục riêng của app |

## Đối chiếu với tên trong yêu cầu

Vài thành phần có tên khác với bản yêu cầu vì được chia nhỏ theo trách nhiệm.

| Tên trong yêu cầu | Trong code |
|---|---|
| AutomationEngine, GameStateMachine, SafetyManager, RecoveryManager | cùng tên, `:core` |
| GameStateDetector | `ScreenClassifier` và `ImageRecognitionEngine` trong `:vision`, `ScreenRouter` trong `:core` |
| ScreenCaptureManager, AccessibilityGestureService, SessionManager, LogManager, CalibrationManager | cùng tên, `:app` |
| ImageRecognitionEngine | cùng tên, `:vision` |
| TemplateMatchingEngine | `TemplateMatcher`, `IconFinder` |
| OCRManager | `MlKitTextReader`, `DigitReader`, `NumberReader` |
| OpponentScanner, OpponentValidator | cùng tên, `:core` |
| BattleController | `BattleHandler`, `BattleMonitor` |
| HeroController, TroopController, SpellController | cùng tên, `:core` |
| RewardCollector | `ClaimRewardHandler`, `CollectItemsHandler` |
| ChestManager, ResourceTracker, StatisticsManager | cùng tên, `:core` |
| FloatingOverlayService | `FloatingOverlay` (cửa sổ) và `FarmForegroundService` (dịch vụ) |

Các package `app`, `core`, `automation`, `vision`, `ocr`, `battle`, `reward`, `navigation`, `capture`, `accessibility`, `overlay`, `calibration`, `database`, `settings`, `statistics`, `recovery` nằm trải trên ba module. Code kiểm thử nằm trong package `testing` của các bộ test và trong module `:simulator`.

## Kiểm thử

| Tầng | Chạy ở đâu | Kiểm tra gì |
|---|---|---|
| Unit test `:core:test`, `:vision:test` | JVM | Từng luật, từng bộ đọc |
| Unit test `:simulator:testDebugUnitTest` | JVM | Camera, đường, tường của trình mô phỏng khớp số đọc từ game; `HeroController` thật đi hết 40 con đường khác nhau |
| Integration test `integrationTest` | JVM | Engine thật với game mô phỏng trong bộ nhớ; nhận diện trên khung hình ghép |
| Test thiết bị `app/src/androidTest` | Emulator | APK thật với ghi màn hình, cử chỉ, ML Kit thật, và app `:simulator` thay cho game |
| Chạy với game thật | Emulator hoặc máy của bạn | [EMULATOR_TEST_REPORT.md](EMULATOR_TEST_REPORT.md) |

Trình mô phỏng vẽ trận đấu qua cùng camera, cùng kích thước đường, tốc độ hero và thời gian trận như số đọc từ mã của game. Mỗi lần gọi quân, một nhóm lính hiện ra và đi cùng hero, để bài thử có đúng cái khó của trận thật: quân che mặt đất. Mọi hình vẽ là của dự án. Nó giúp bắt lỗi của app, không chứng minh được app đúng với game thật.

Bản phát hành không chứa công tắc nào để đổi sang trình mô phỏng. APK test thay lớp `Application` khi chạy, nên code phát hành giữ nguyên.
