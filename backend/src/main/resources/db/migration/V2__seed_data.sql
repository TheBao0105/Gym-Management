/* =====================================================================
   V2 - Seed dữ liệu danh mục (gói tập, phòng tập, huấn luyện viên)
   Tài khoản ADMIN KHÔNG seed ở đây: được tạo bởi DataInitializer
   từ biến môi trường (mật khẩu được mã hóa BCrypt).
   ===================================================================== */

INSERT INTO gym_packages (code, name, description, benefits, price, original_price, duration_months,
                          category, pt_sessions_included, allow_sauna, allow_guests, is_popular, status)
VALUES
(N'FIT-03M', N'Standard Gym Fit',
 N'Gói tập thể hình tiêu chuẩn, không giới hạn số lượt vào sàn tập gym và máy cardio.',
 N'Tập luyện không giới hạn khung giờ (06:00 - 22:00)
Sử dụng đầy đủ máy tạ và máy Cardio
Tủ đồ cá nhân
01 buổi định hướng tập luyện cùng HLV',
 2400000, 2800000, 3, N'BASIC', 1, 0, 0, 0, N'ACTIVE'),

(N'SLV-06M', N'VIP Silver Pass',
 N'Tận hưởng toàn diện khu tập tạ, phòng xông hơi và các lớp Group X.',
 N'Bao gồm toàn bộ quyền lợi Standard Gym
Miễn phí xông hơi Sauna & Steambath
Tham gia tất cả các lớp Group X (Yoga, Zumba, HIIT)
03 buổi tập 1-1 cùng HLV cá nhân (PT)
Khăn tập và nước uống miễn phí mỗi ngày',
 4900000, 5800000, 6, N'SILVER', 3, 1, 0, 0, N'ACTIVE'),

(N'GLD-12M', N'VIP Gold Athletics',
 N'Gói tập được yêu thích nhất: đầy đủ tiện ích, xông hơi, đo InBody định kỳ và 10 buổi PT.',
 N'Tặng 10 buổi Huấn luyện viên PT 1-1
Xông hơi khô/ướt Sauna & Bể sục Jacuzzi
Đo chỉ số cơ thể InBody hàng tháng
Được dẫn 1 người bạn đi cùng vào cuối tuần
Khăn tắm và nước uống không giới hạn',
 8900000, 11500000, 12, N'GOLD', 10, 1, 1, 1, N'ACTIVE'),

(N'DIA-24M', N'Diamond Black All-Access',
 N'Toàn quyền sử dụng mọi tiện ích, 25 buổi PT và tư vấn dinh dưỡng riêng.',
 N'Toàn quyền sử dụng mọi khu vực trong 24 tháng
Tặng 25 buổi PT cá nhân kèm giáo án dinh dưỡng
Tủ đồ riêng và đỗ xe miễn phí
Phòng tắm VIP riêng
Bộ quà tặng: Túi thể thao, Bình giữ nhiệt',
 15900000, 21000000, 24, N'DIAMOND', 25, 1, 1, 0, N'ACTIVE'),

(N'PT-30S', N'Gói PT Chuyên Biệt (30 Buổi)',
 N'Huấn luyện viên cá nhân 1-1 chuyên sâu: tăng cơ, giảm mỡ theo mục tiêu.',
 N'30 buổi tập 1-1 cùng HLV có chứng chỉ quốc tế
Giáo án thiết kế riêng theo thể trạng
Thực đơn dinh dưỡng tham khảo hàng ngày',
 12000000, 15000000, 3, N'PT_ONLY', 30, 1, 0, 0, N'ACTIVE');

INSERT INTO rooms (code, name, room_type, description, capacity, equipment_count, equipment_highlights, status)
VALUES
(N'R-FREEWEIGHT', N'Sàn Tạ Free-Weights & Máy Selectorized', N'GYM_FLOOR',
 N'Khu vực tập tạ nặng, ghế Bench Press, Dumbbell 2kg - 60kg, Power Rack & Deadlift Platform.',
 90, 65, N'Power Rack x4
Dumbbell & Barbell
Leg Press 45 độ
Smith Machine x2', N'ACTIVE'),

(N'R-CARDIO', N'Khu Vực Cardio', N'GYM_FLOOR',
 N'Máy chạy bộ, máy leo cầu thang, xe đạp gió và máy chèo thuyền.',
 50, 38, N'Máy chạy bộ x16
Máy leo cầu thang x6
Máy chèo thuyền x4
Xe đạp gió x4', N'ACTIVE'),

(N'R-STUDIO1', N'Studio Group-X & Yoga', N'YOGA',
 N'Sàn gỗ chuyên dụng tiêu âm, trang bị thảm Yoga, bóng Pilates và dây kháng lực.',
 25, 30, N'Thảm Yoga x30
Bóng Swiss Ball
Gạch Yoga
Dây kháng lực', N'ACTIVE'),

(N'R-BOXING', N'Võ Đài Boxing & Combat', N'BOXING',
 N'Sàn đài boxing, bao cát hạng nặng, găng tay và dụng cụ đỡ đòn.',
 20, 22, N'Võ đài 5x5m
Bao cát x8
Bóng phản xạ x4
Găng tay thi đấu', N'ACTIVE'),

(N'R-SAUNA', N'Khu Phục Hồi Sauna & Jacuzzi', N'SAUNA',
 N'Phòng xông khô, xông ướt và bể sục Jacuzzi.',
 18, 8, N'Lò xông đá
Bể Jacuzzi
Bể ngâm lạnh', N'ACTIVE');

INSERT INTO trainers (code, full_name, nickname, phone, email, specialties, certifications, bio,
                      experience_years, hourly_rate, status)
VALUES
(N'PT-01', N'Nguyễn Tuấn Anh', N'Coach Kevin', N'0903344556', N'tuananh.pt@apex.gym',
 N'Tăng cơ Hypertrophy
Thể hình Men Physique
Sửa dáng & Lệch cơ',
 N'NASM Certified Personal Trainer
NASM Corrective Exercise Specialist',
 N'7 năm kinh nghiệm huấn luyện thể hình. Chứng chỉ quốc tế NASM CPT & CES.',
 7, 450000, N'ACTIVE'),

(N'PT-02', N'Trần Long', N'Coach Dragon', N'0908877665', N'tranlong.boxing@apex.gym',
 N'Kickboxing
MMA Combat
Giảm mỡ HIIT',
 N'Chứng chỉ Huấn luyện Boxing
ACE Certified Personal Trainer',
 N'Cựu VĐV Muay Thái & Kickboxing. Phong cách huấn luyện năng động, tập trung đốt calo và phản xạ.',
 6, 400000, N'ACTIVE'),

(N'PT-03', N'Đặng Diệu Hương', N'Master Hương', N'0919988776', N'dieuhuong.yoga@apex.gym',
 N'Yoga
Pilates
Phục hồi chức năng vận động',
 N'Yoga Alliance RYT-500',
 N'Huấn luyện viên Yoga & Pilates, chú trọng hơi thở, sự linh hoạt và phục hồi.',
 9, 380000, N'ACTIVE');
