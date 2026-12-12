# Hệ thống Quản lý Nhân sự (HRM System)

Ứng dụng web quản lý nhân sự toàn diện xây dựng bằng **Spring Boot**, **Thymeleaf** và **MySQL**, hỗ trợ đầy đủ vòng đời nhân sự từ tổ chức, hồ sơ nhân viên, hợp đồng lao động, chấm công, nghỉ phép đến tính lương, chốt lương, chi trả và in phiếu lương.

---

## Tính năng chính

### Cổng Quản trị (`ADMIN` / `HR`)
- **Tổng quan (Dashboard):** thống kê nhân sự tức thời, nhân viên mới trong tháng, số người nghỉ hôm nay, đơn chờ duyệt, biểu đồ cột quỹ lương 12 tháng (Chart.js) và cảnh báo hợp đồng sắp hết hạn / quá hạn.
- **Phòng ban & Chức vụ:** quản lý danh mục phòng ban, chức vụ và mức phụ cấp chức vụ.
- **Hồ sơ nhân viên:** tìm kiếm, lọc theo phòng ban/trạng thái, thêm/sửa hồ sơ, xử lý nghỉ việc (tự động khóa tài khoản và chấm dứt hợp đồng đang hiệu lực).
- **Hợp đồng lao động:** tạo mới, gia hạn, chấm dứt hợp đồng; đảm bảo mỗi nhân viên đang làm việc chỉ có 1 hợp đồng hiệu lực.
- **Chấm công:** bảng lưới chấm công theo Tháng/Năm/Phòng ban, hỗ trợ ký hiệu `X` (đủ công), `M` (đi muộn), `X/2` (chưa check-out – 0.5 công), `P` (có phép), `K` (không phép); tự khóa sửa công khi bảng lương đã chốt.
- **Quản lý nghỉ phép:** duyệt / từ chối đơn kèm lý do; tự kiểm tra & trừ phép năm, tự đồng bộ ngày nghỉ làm việc (T2–T6) sang bảng chấm công.
- **Tính lương & Phiếu lương:** tính lương tự động theo ngày công thực tế + phụ cấp − BHXH 10.5% (chỉ trừ khi công ≥ 14 ngày), **Chốt bảng lương**, **Mở chốt** (chỉ `ADMIN`, khi chưa chi trả), **Đánh dấu đã trả** và in phiếu lương khổ A4.
- **Quản lý tài khoản (chỉ `ADMIN`):** cấp tài khoản, phân quyền (`ADMIN` / `HR` / `EMPLOYEE`), khóa/mở khóa và đặt lại mật khẩu.

### Cổng Nhân viên (`EMPLOYEE`)
- **Chấm công trực tuyến:** đồng hồ thời gian thực, Check-in / Check-out và xem lịch sử chấm công theo Tháng/Năm.
- **Đơn xin nghỉ phép:** theo dõi quỹ phép năm (Tổng / Đã dùng / Còn lại), gửi đơn nghỉ phép (tự bỏ Thứ 7/Chủ nhật, chặn trùng ngày) và hủy đơn đang chờ duyệt.
- **Phiếu lương cá nhân:** xem chi tiết và in phiếu lương các kỳ đã chốt / đã chi trả.
- **Hồ sơ cá nhân:** xem thông tin cá nhân, hợp đồng hiện tại và tự đổi mật khẩu (mã hóa BCrypt).

---

## Công nghệ sử dụng

| Thành phần | Công nghệ |
|---|---|
| Ngôn ngữ & Runtime | Java 21 |
| Backend Framework | Spring Boot 4.2.0 (Spring Web MVC, Spring Data JPA / Hibernate) |
| Bảo mật mật khẩu | Spring Security Crypto (`BCryptPasswordEncoder`) & Session Interceptor |
| Giao diện (Frontend) | Thymeleaf, Bootstrap 5.3, Bootstrap Icons, Chart.js 4 |
| Cơ sở dữ liệu | MySQL (InnoDB, `utf8mb4_unicode_ci`) |
| Build Tool | Maven Wrapper (`mvnw` / `mvnw.cmd`) |

---

## Hướng dẫn chạy dự án (3 bước với XAMPP)

### Yêu cầu môi trường
- **JDK 21** trở lên
- **XAMPP** (hoặc MySQL Server chạy ở cổng mặc định `3306`, user `root`, mật khẩu trống — có thể chỉnh tại `src/main/resources/application.properties`)

### Bước 1: Khởi động MySQL và nạp cơ sở dữ liệu mẫu
1. Mở **XAMPP Control Panel**, bấm **Start** cho **Apache** và **MySQL**.
2. Truy cập **phpMyAdmin** tại `http://localhost/phpmyadmin`.
3. Vào tab **Nhập (Import)** → chọn file **`database/hrm_system.sql`** → bấm **Thực hiện (Import)**.

*(Hoặc nạp nhanh bằng dòng lệnh MySQL CLI:)*
```powershell
C:\xampp\mysql\bin\mysql.exe -u root --default-character-set=utf8mb4 -e "SOURCE database/hrm_system.sql"
```

### Bước 2: Chạy ứng dụng Spring Boot
Mở terminal tại thư mục gốc dự án (chứa `pom.xml`) và chạy:
```powershell
.\mvnw.cmd spring-boot:run
```
*(Trên macOS/Linux dùng `./mvnw spring-boot:run`.)*

### Bước 3: Truy cập trình duyệt
Mở trình duyệt vào địa chỉ:
- **http://localhost:8080** (tự động chuyển sang trang đăng nhập `/login`)

---

## Tài khoản đăng nhập mẫu

File `database/hrm_system.sql` đã tạo sẵn **6 phòng ban, 5 chức vụ, 24 nhân viên, 24 hợp đồng, 10 đơn nghỉ phép, chấm công Tháng 11–12/2026 và bảng lương 11 tháng (01–11/2026)**.

| Vai trò | Tên đăng nhập | Mật khẩu | Nhân viên liên kết | Trạng thái | Ghi chú |
|---|---|---|---|---|---|
| **ADMIN** | `admin` | `123456` | NV0001 – Nguyễn Minh Quân | `ACTIVE` | Toàn quyền hệ thống, quản lý tài khoản & mở chốt lương |
| **HR** | `hr01` | `123456` | NV0002 – Trần Thị Thu Hà | `ACTIVE` | Quản trị nhân sự, chấm công, nghỉ phép, tính lương |
| **EMPLOYEE** | `nv0003` → `nv0024` | `123456` | Nhân viên tương ứng | `ACTIVE` | Trừ `nv0006` & `nv0011` (dùng Cổng nhân viên) |
| **EMPLOYEE** | `nv0006`, `nv0011` | `123456` | Nhân viên đã nghỉ việc | `LOCKED` | Tài khoản mẫu bị khóa để kiểm thử bảo mật |

> **Lưu ý:** Mật khẩu mẫu `123456` sẽ tự động được mã hóa nâng cấp sang **BCrypt** ngay trong lần đăng nhập đầu tiên.

---

## Cấu trúc thư mục chính

```text
hrm-system/
├── database/
│   └── hrm_system.sql           # Script khởi tạo 8 bảng & dữ liệu mẫu demo
├── src/main/java/com/example/hrm/
│   ├── config/                  # AuthInterceptor, WebConfig, GlobalExceptionHandler
│   ├── controller/              # Các Controller cho Cổng Admin và Cổng Nhân viên
│   ├── entity/                  # 8 JPA Entity khớp schema MySQL
│   ├── repository/              # 8 Spring Data JPA Repository
│   └── util/                    # PasswordUtil (BCrypt + tương thích ngược)
├── src/main/resources/
│   ├── static/css/hrm.css       # Giao diện tối giản & @media print in phiếu lương
│   ├── templates/               # Giao diện Thymeleaf (admin, employee, layout, login, error)
│   └── application.properties   # Cấu hình kết nối MySQL & Hibernate validate
└── pom.xml
```
