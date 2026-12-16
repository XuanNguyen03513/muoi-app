package vn.muoi.troly

import android.location.Location
import kotlinx.coroutines.flow.MutableStateFlow

/** Trạng thái chung giữa màn hình và dịch vụ chuyến đi. Chỉ nằm trong bộ nhớ điện thoại. */
object TrangThai {
    val viTri = MutableStateFlow<Location?>(null)
    val dangChay = MutableStateFlow(false)
    /** Lý do dịch vụ phải dừng (nếu có), để màn hình báo cho chủ xe. */
    val loi = MutableStateFlow<String?>(null)
}
