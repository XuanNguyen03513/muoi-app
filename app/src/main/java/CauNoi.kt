package vn.muoi.troly

/** Ba chế độ của trợ lý (theo đặc tả). */
enum class CheDo { HAI_HUOC, THUONG, NGHIEM_TUC }

/**
 * Câu nói của Muối. Muối là nữ, xưng "em".
 * Gọi chủ xe "bố ku Hải" khi chào và đùa (đọc là "cu"), gọi "anh" khi cảnh báo gấp.
 * Bật "có khách": không đùa, không gọi biệt danh.
 * Mỗi tình huống có nhiều câu, chọn ngẫu nhiên và không lặp lại câu vừa nói.
 */
class CauNoi(private val ngauNhien: java.util.Random = java.util.Random()) {
    private val DAN_LAN = Regex(", đi thẳng thì anh tránh (các )?làn đó")
    var cheDo = CheDo.THUONG
    var coKhach = false
    private val vuaNoi = HashMap<String, Int>()

    private val cheDoThat get() = if (coKhach && cheDo == CheDo.HAI_HUOC) CheDo.THUONG else cheDo
    /** Viết "ku" nhưng máy đọc phải là "cu". */
    private val biDanh get() = if (coKhach) "anh" else "bố cu Hải"

    fun chao(): String = chon("chao", when (cheDoThat) {
        CheDo.HAI_HUOC -> listOf(
            "Muối lên xe rồi đây, $biDanh lái cẩn thận nhé!",
            "Xin chào $biDanh! Hôm nay em canh camera, $biDanh lo vô lăng nha.",
            "Thắt dây an toàn chưa $biDanh? Muối sẵn sàng rồi.",
            "Em đây! Camera nào ló mặt là em báo liền.",
            "Đi thôi $biDanh ơi, đường xa có Muối là mặn mà ngay.",
            "Muối có mặt! Chúc $biDanh thượng lộ bình an.",
            "Chào $biDanh, hôm nay mình đi chậm mà chắc nha.",
            "Muối khởi động xong, mắt em mở to hết cỡ rồi.",
        )
        CheDo.THUONG -> listOf(
            "Muối đã sẵn sàng. Chúc anh đi đường an toàn.",
            "Bắt đầu chuyến đi. Em sẽ báo camera và tốc độ.",
            "Em đã bật cảnh báo. Anh lái xe an toàn nhé.",
            "Chuyến đi bắt đầu. Có camera em sẽ nhắc anh.",
            "Muối đi cùng anh. Chúc anh thượng lộ bình an.",
            "Đã bật theo dõi camera và tốc độ.",
            "Xin chào. Em sẵn sàng cảnh báo rồi.",
            "Sẵn sàng. Anh nhớ thắt dây an toàn.",
        )
        CheDo.NGHIEM_TUC -> listOf("Đã bật cảnh báo.", "Bắt đầu theo dõi.", "Sẵn sàng.", "Cảnh báo đã bật.")
    })

    fun ketThuc(): String = chon("ket_thuc", when (cheDoThat) {
        CheDo.HAI_HUOC -> listOf(
            "Tới nơi rồi, $biDanh vất vả rồi!", "Kết thúc chuyến đi. Muối nghỉ chút đây.",
            "Hết chuyến rồi, $biDanh lái giỏi lắm!", "Xong chuyến. Hẹn $biDanh lần sau nha.",
            "Muối tắt máy đây, $biDanh nghỉ ngơi nhé.", "Về đích an toàn, tuyệt vời $biDanh ơi!",
            "Chuyến đi kết thúc, không vé phạt nào nhé!", "Muối xuống xe đây, tạm biệt $biDanh.",
        )
        CheDo.THUONG -> listOf("Đã kết thúc chuyến đi.", "Kết thúc chuyến đi. Hẹn gặp lại anh.",
            "Chuyến đi đã xong.", "Em tắt cảnh báo nhé.", "Đã dừng theo dõi.", "Hết chuyến. Cảm ơn anh.",
            "Kết thúc. Anh nghỉ ngơi nhé.", "Đã tắt Muối.")
        CheDo.NGHIEM_TUC -> listOf("Đã kết thúc.", "Dừng cảnh báo.", "Kết thúc chuyến đi.", "Đã tắt.")
    })

    fun camera(s: SuKien.CameraPhiaTruoc): String {
        val loai = tenLoai(s.camera.loai)
        val chuaChac = if (s.camera.tinCay == "thap") ", chưa chắc chắn" else ""
        val m = lamTronMet(s.khoangCachM)
        // Đang trên đường trên cao: vẫn nói (phòng khi GPS nhầm tầng), nhưng nói rõ là của đường bên dưới.
        if (s.oDuongDuoi && s.buoc <= 2) return "Còn $m mét, đường bên dưới có camera đèn đỏ$chuaChac."
        return when (s.buoc) {
            1 -> chon("cam1", when (cheDoThat) {
                CheDo.HAI_HUOC -> listOf(
                    "Phía trước $m mét có $loai$chuaChac. $biDanh để ý nhé.",
                    "Ê $biDanh, $m mét nữa có $loai$chuaChac đó.",
                    "Còn $m mét là tới $loai$chuaChac. Đi đẹp nha.",
                    "$loai ở trước $m mét$chuaChac. Cười lên cho đẹp ảnh nào.",
                    "Báo $biDanh: $m mét nữa có $loai$chuaChac.",
                    "Muối thấy $loai cách $m mét$chuaChac rồi đó.",
                    "Chú ý nhé, $loai phía trước $m mét$chuaChac.",
                    "Sắp tới $loai$chuaChac, còn khoảng $m mét.",
                )
                CheDo.THUONG -> listOf(
                    "Phía trước $m mét có $loai$chuaChac.",
                    "Còn $m mét tới $loai$chuaChac.",
                    "Chú ý, $loai cách $m mét$chuaChac.",
                    "$loai phía trước, khoảng $m mét$chuaChac.",
                    "Sắp có $loai$chuaChac, còn $m mét.",
                    "Anh chú ý, $m mét nữa có $loai$chuaChac.",
                    "Có $loai ở phía trước $m mét$chuaChac.",
                    "Lưu ý $loai, cách $m mét$chuaChac.",
                )
                CheDo.NGHIEM_TUC -> listOf("$loai, $m mét$chuaChac.", "Phía trước $m mét, $loai$chuaChac.",
                    "Chú ý $loai, $m mét$chuaChac.", "$m mét, $loai$chuaChac.")
            })
            2 -> {
                // Cảnh báo gần là cảnh báo gấp: gọi "anh", câu ngắn.
                val vietTat = when (s.camera.loai) {
                    "den_do" -> "Đèn đỏ có camera, anh dừng đúng vạch."
                    "toc_do" -> "Camera tốc độ, anh giữ tốc độ."
                    "di_dong" -> "Điểm bắn tốc độ, anh giảm tốc."
                    else -> "Camera phạt nguội, anh đi đúng làn."
                }
                chon("cam2", when (cheDoThat) {
                    CheDo.NGHIEM_TUC -> listOf("$m mét. $vietTat", "Sắp tới. $vietTat")
                    else -> listOf("Còn $m mét. $vietTat", "Gần tới rồi anh. $vietTat",
                        "Anh chú ý, $m mét. $vietTat", "Sắp qua camera. $vietTat")
                }) + (if (chuaChac.isNotEmpty()) " Điểm này chưa chắc chắn." else "")
            }
            else -> chon("cam3", when (cheDoThat) {
                CheDo.HAI_HUOC -> listOf(
                    "Qua rồi! Ngon lành $biDanh ơi.", "Đã qua camera, thở phào nhé.",
                    "Xong một em camera. Tiếp tục thôi!", "Qua êm ru, $biDanh đỉnh thật.",
                    "Camera ở sau lưng rồi. Không lo nữa.", "Đã qua. Muối chấm $biDanh mười điểm.",
                    "Vượt ải thành công!", "Qua rồi nhé, nhưng vẫn đi cẩn thận nha.",
                )
                CheDo.THUONG -> listOf("Đã qua camera.", "Đã qua.", "Qua camera rồi anh.",
                    "Camera đã ở phía sau.", "Đã đi qua điểm camera.", "Xong, đã qua camera.",
                    "Anh đã qua camera.", "Đã qua điểm giám sát.")
                CheDo.NGHIEM_TUC -> listOf("Đã qua.", "Đã qua camera.", "Qua điểm camera.", "Hết vùng camera.")
            })
        }
    }

    fun tocDo(s: SuKien.QuaTocDo): String {
        val uoc = if (s.laUocTinh) ", theo luật chung" else ""
        // Có hai đường chạy sát nhau, GPS không biết chắc xe ở đường nào: nói thật, không quả quyết.
        s.gioiHanKia?.let { return if (it > s.gioiHan) "Anh xem biển giúp em, đường này có thể chỉ ${s.gioiHan}, đường sát bên $it." else "Anh xem biển giúp em, giới hạn có thể là ${s.gioiHan}." }
        if (s.gap) return chon("toc_gap", listOf(
            "Anh ơi chậm lại! Giới hạn ${s.gioiHan}$uoc.",
            "Quá nhanh anh ơi! Đường này ${s.gioiHan}$uoc.",
            "Giảm tốc ngay anh! Giới hạn ${s.gioiHan} cây số giờ$uoc.",
            "Anh đang chạy ${s.tocDo}, giới hạn chỉ ${s.gioiHan}$uoc.",
        ))
        return chon("toc", when (cheDoThat) {
            CheDo.HAI_HUOC -> listOf(
                "$biDanh ơi, hơi nhanh rồi. Giới hạn ${s.gioiHan}$uoc.",
                "Chân phải nhẹ thôi $biDanh, đường này ${s.gioiHan}$uoc.",
                "Chạy ${s.tocDo} rồi đó, giới hạn ${s.gioiHan}$uoc nha.",
                "Từ từ thôi $biDanh, vé phạt đắt lắm. Giới hạn ${s.gioiHan}$uoc.",
                "Muối hơi run rồi, giới hạn ${s.gioiHan}$uoc thôi.",
                "Giảm chút xíu nha, đường này ${s.gioiHan}$uoc.",
                "Nhanh quá rồi, giới hạn ${s.gioiHan}$uoc đó $biDanh.",
                "Đi chậm lại tí, ${s.gioiHan} cây số giờ$uoc thôi.",
            )
            CheDo.THUONG -> listOf(
                "Anh đang quá tốc độ. Giới hạn ${s.gioiHan}$uoc.",
                "Giới hạn ${s.gioiHan}$uoc, anh giảm tốc nhé.",
                "Vượt tốc độ. Đường này ${s.gioiHan}$uoc.",
                "Anh chạy ${s.tocDo}, giới hạn ${s.gioiHan}$uoc.",
                "Chú ý tốc độ, giới hạn ${s.gioiHan}$uoc.",
                "Quá tốc độ cho phép, ${s.gioiHan}$uoc.",
                "Anh giảm tốc, giới hạn ${s.gioiHan} cây số giờ$uoc.",
                "Tốc độ vượt mức ${s.gioiHan}$uoc.",
            )
            CheDo.NGHIEM_TUC -> listOf("Quá tốc độ. Giới hạn ${s.gioiHan}$uoc.", "Giới hạn ${s.gioiHan}$uoc.",
                "Giảm tốc. ${s.gioiHan}$uoc.", "Vượt ${s.gioiHan}$uoc.")
        })
    }

    /**
     * Nhắc trước ngã tư, ví dụ:
     * "Phía trước 300 mét cấm rẽ trái và cấm quay đầu, cấm đến 9 giờ. Làn phải cùng chỉ rẽ phải, đi thẳng thì anh tránh làn đó."
     */
    fun ngaTu(s: SuKien.NgaTuPhiaTruoc): String {
        val m = lamTronMet(s.khoangCachM)
        val dau = if (cheDoThat == CheDo.NGHIEM_TUC) "$m mét," else "Phía trước $m mét"
        val cau = ArrayList<String>()
        if (s.cam.isNotEmpty()) {
            var c = "$dau " + MoTaNgaTu.moTaCam(s.cam, s.diem.ten)
            s.denPhut?.let { c += ", cấm đến " + chuGio(it) }
            cau.add(c)
        }
        val lan = s.lan
        if (lan != null) {
            val (chiRe, soLan) = MoTaNgaTu.lanChiRe(lan)
            if (chiRe.isNotEmpty()) {
                val tranh = if (soLan > 1) "đi thẳng thì anh tránh các làn đó" else "đi thẳng thì anh tránh làn đó"
                val l = MoTaNgaTu.noi(chiRe) + ", " + tranh
                cau.add(if (cau.isEmpty()) "$dau, $l" else l.replaceFirstChar { it.uppercase() })
            }
        }
        var ra = cau.joinToString(". ") + "."
        if (cheDoThat == CheDo.HAI_HUOC && s.cam.isNotEmpty()) {
            ra += " " + chon("nga_tu_dua", listOf(
                "Rẽ bậy là mất tiền đó $biDanh.", "Theo biển mà đi cho lành nha.",
                "Camera ngã tư soi kỹ lắm đó.", "Muối nhắc trước rồi nhé.",
            ))
        }
        return ra
    }

    private var lucDanLan = Long.MIN_VALUE / 2

    /** Lời dặn "đi thẳng thì anh tránh làn đó" chỉ nói một lần trong 3 phút; biển cấm và làn thì lần nào cũng nói đủ. */
    fun ngaTuGon(s: SuKien.NgaTuPhiaTruoc, now: Long): String {
        val day = ngaTu(s)
        val gon = day.replace(DAN_LAN, "")
        if (gon == day) return day
        if (now - lucDanLan in 0 until 180_000) return gon
        lucDanLan = now
        return day
    }

    private val lucNoiDu = HashMap<String, Long>()   // loại camera -> lúc nói câu gần đầy đủ lần cuối

    /** Đoạn camera dày: trong 90 giây sau một câu đầy đủ, camera cùng loại chỉ nói "Camera phạt nguội, 200 mét." */
    fun cameraGan(s: SuKien.CameraPhiaTruoc, now: Long): String {
        if (s.oDuongDuoi || s.camera.tinCay == "thap") return camera(s)
        val truoc = lucNoiDu[s.camera.loai]
        if (truoc != null && now - truoc in 0 until 90_000)
            return "${tenLoai(s.camera.loai).replaceFirstChar { it.uppercase() }}, ${lamTronMet(s.khoangCachM)} mét."
        lucNoiDu[s.camera.loai] = now
        return camera(s)
    }

    /** Câu nói kèm mức ưu tiên và hạn chót phải bắt đầu nói. Dùng chung cho xe thật và lái thử. */
    fun cho(s: SuKien, now: Long): CauCho = when (s) {
        is SuKien.CameraPhiaTruoc -> when (s.buoc) {
            2 -> CauCho(cameraGan(s, now), if (s.oDuongDuoi) 2 else 3, now + 5000)
            1 -> CauCho(camera(s), 2, now + 6000)
            else -> CauCho(camera(s), 0, now + 2000)
        }
        is SuKien.QuaTocDo -> CauCho(tocDo(s), if (s.gap) 3 else 2, now + 6000)
        is SuKien.NgaTuPhiaTruoc -> CauCho(ngaTuGon(s, now), 2, now + 6000)
        is SuKien.VaoDoanCam -> CauCho(doanCam(s), if (s.doan.loai == "cam_o_to") 3 else 2, now + 8000)
        is SuKien.SapQuaToc -> CauCho(sapQuaToc(s), 1, now + 3000)
        is SuKien.VaoKhuDanCu -> CauCho(vaoKhuDanCu(s), 1, now + 8000)
        is SuKien.LuuYPhiaTruoc -> CauCho(luuY(s), 1, now + 8000)
        is SuKien.VungThieu -> CauCho(vungThieu(s), 1, now + 60_000)
        is SuKien.TrenTuyenCamera -> CauCho(tuyenCamera(s), 1, now + 60_000)
    }

    /** "Bố cu Hải ơi, Quốc lộ 2 có nhiều camera phạt nguội, em chưa biết đúng chỗ nào. Mình giữ đúng tốc độ nhé." */
    fun tuyenCamera(s: SuKien.TrenTuyenCamera): String {
        val co = if (s.tuyen.nhieu) "có nhiều camera phạt nguội" else "có camera phạt nguội"
        val cau = "${s.tuyen.tenNoi} $co, em chưa biết đúng chỗ nào"
        return when (cheDoThat) {
            CheDo.HAI_HUOC -> "$biDanh ơi, " + (if (s.tuyen.laCaoToc) cau.replaceFirstChar { it.lowercase() } else cau) + ". Mình giữ đúng tốc độ nhé."
            CheDo.THUONG -> "$cau. Anh giữ đúng tốc độ nhé."
            CheDo.NGHIEM_TUC -> "$cau."
        }
    }

    fun vungThieu(s: SuKien.VungThieu): String =
        if (s.loai == "camera") "Khu vực này em chưa biết vị trí camera. Em im lặng không có nghĩa là không có camera, anh để ý giúp em."
        else "Khu vực này em chưa có dữ liệu đường, em không cảnh báo được tốc độ và camera."

    /** Nhắc sớm: "Anh yêu, nhẹ chân ga, sắp quá tốc độ cho phép 60 ki lô mét trên giờ." */
    fun sapQuaToc(s: SuKien.SapQuaToc): String {
        val cau = "sắp quá tốc độ cho phép ${s.gioiHan} ki lô mét trên giờ" + (if (s.laUocTinh) ", theo luật chung." else ".")
        // Có khách hoặc chế độ nghiêm túc: nói gọn, không đùa.
        return if (coKhach || cheDo == CheDo.NGHIEM_TUC) cau.replaceFirstChar { it.uppercase() } else "Anh yêu, nhẹ chân ga, $cau"
    }

    fun vaoKhuDanCu(s: SuKien.VaoKhuDanCu): String =
        "Vào khu đông dân cư, giới hạn ${s.gioiHan}" + (if (s.laUocTinh) ", theo luật chung." else ".")

    /** "Phía trước khoảng 500 mét có trường Tiểu học X, anh đi chậm." */
    fun luuY(s: SuKien.LuuYPhiaTruoc): String {
        val m = s.khoangCachM
        val xa = if (m >= 950) "khoảng ${Math.round(m / 1000.0)} ki lô mét" else "khoảng ${maxOf(100, (m + 50) / 100 * 100)} mét"
        val t = docTat(s.diem.ten.trim())
        return if (s.diem.loai == "truong") {
            val ten = when {
                t.isEmpty() -> "trường học"
                // Bản đồ có chỗ gõ sai dấu ("Trưòng"): sửa lại cho máy đọc đúng.
                Regex("(?iu)^tr[uư][oòóờ]ng\\s").containsMatchIn(t) -> t.replaceFirst(Regex("(?iu)^tr[uư][oòóờ]ng"), "Trường")
                Regex("(?iu)^(mầm non|nhà trẻ|lớp)").containsMatchIn(t) -> t
                else -> "trường $t"
            }
            "Phía trước $xa có $ten, anh đi chậm."
        } else {
            // Bản đồ có ghi cả siêu thị là "chợ": chỉ đọc tên khi tên bắt đầu bằng "Chợ".
            val ten = if (Regex("(?iu)^chợ\\s").containsMatchIn(t)) t else "chợ"
            "Phía trước $xa có $ten, đông người, anh đi chậm."
        }
    }
    /**
     * Vào đoạn cấm: "Bắt đầu đoạn cấm vượt, dài khoảng 2 ki lô mét." /
     * "Anh ơi, đây là đường cấm ô tô, cấm đến 9 giờ. Anh xem biển giúp em."
     */
    fun doanCam(s: SuKien.VaoDoanCam): String {
        val gio = s.denPhut?.let { ", cấm đến " + chuGio(it) } ?: ""
        return if (s.doan.loai == "cam_vuot") {
            val dai = when {
                s.conLaiM >= 1500 -> ", dài khoảng ${Math.round(s.conLaiM / 1000.0)} ki lô mét"
                s.conLaiM >= 300 -> ", dài khoảng ${lamTronMet(s.conLaiM)} mét"
                else -> ""
            }
            "Bắt đầu đoạn cấm vượt$dai$gio."
        } else {
            val t = s.doan.ten
            val ten = when {
                t.isEmpty() -> "đường này"
                Regex("(?iu)^(đường|phố|ngõ|ngách|hẻm|cầu)\\s").containsMatchIn(t) -> t
                else -> "đường $t"
            }
            "Anh ơi, $ten cấm ô tô$gio. Anh xem biển giúp em."
        }
    }

    /** Viết tắt thường gặp trong tên trường, đọc thành chữ đầy đủ. */
    private fun docTat(t: String): String {
        var s = t
        for ((tat, du) in listOf("THCS" to "Trung học cơ sở", "THPT" to "Trung học phổ thông", "PTTH" to "Phổ thông trung học",
                "PTCS" to "Phổ thông cơ sở", "GDTX" to "Giáo dục thường xuyên", "MN" to "Mầm non", "DL" to "dân lập"))
            s = s.replace(Regex("(?<![\\p{L}\\d])" + tat + "(?![\\p{L}\\d])"), du)
        return s
    }

    /** 570 phút -> "9 giờ 30"; 540 -> "9 giờ"; 1440 -> "hết ngày". */
    private fun chuGio(phut: Int) = when {
        phut >= 1440 -> "hết ngày"
        phut % 60 == 0 -> "${phut / 60} giờ"
        else -> "${phut / 60} giờ ${phut % 60}"
    }

    private fun tenLoai(loai: String) = when (loai) {
        "den_do" -> "camera đèn đỏ"
        "toc_do" -> "camera tốc độ"
        "di_dong" -> "điểm bắn tốc độ"
        else -> "camera phạt nguội"
    }

    private fun lamTronMet(m: Int) = if (m >= 100) (m + 25) / 50 * 50 else (m + 5) / 10 * 10

    private fun chon(nhom: String, cau: List<String>): String {
        var i = ngauNhien.nextInt(cau.size)
        if (cau.size > 1 && i == vuaNoi[nhom]) i = (i + 1) % cau.size
        vuaNoi[nhom] = i
        return cau[i]
    }
}
