# Muối — trợ lý lái xe

App Android riêng (Kotlin), một người dùng, không phát hành lên cửa hàng.
Cảnh báo camera phạt nguội, camera tốc độ, giới hạn tốc độ; trợ lý giọng nói tên Muối.

- Dữ liệu camera và giới hạn tốc độ: kho [muoi-data](https://github.com/XuanNguyen03513/muoi-data), cập nhật hằng ngày.
- Lộ trình, lịch sử, hồ sơ xe chỉ nằm trên điện thoại. Không lưu biển số.
- File cài đặt mới nhất: https://github.com/XuanNguyen03513/muoi-app/releases/download/moi-nhat/Muoi.apk

Mỗi lần mã thay đổi, GitHub tự dựng file cài đặt (xem `.github/workflows/dung-apk.yml`).
Khóa ký app nằm trong mục bí mật của kho (KHOA_KY_BASE64, KHOA_KY_MAT_KHAU), không nằm trong mã.

Bản đồ: MapLibre (BSD) với nền OpenFreeMap. Dữ liệu bản đồ © những người đóng góp OpenStreetMap.
Mã nguồn phát hành theo giấy phép MIT.
