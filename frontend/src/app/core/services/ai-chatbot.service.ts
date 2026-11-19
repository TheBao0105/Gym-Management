import { Injectable, signal } from '@angular/core';
import { ChatMessage } from '../models/gym.model';

@Injectable({
  providedIn: 'root'
})
export class AiChatbotService {
  messages = signal<ChatMessage[]>([
    {
      id: 'msg-01',
      sender: 'bot',
      text: 'Xin chào! Tôi là **Apex AI Coach** 🤖 - Trợ lý thông minh của CLB Thể hình Apex Gym.\n\nTôi có thể hỗ trợ bạn:\n- 📋 Lên lịch tập và giáo án tăng cơ / giảm mỡ cá nhân hóa\n- 🥗 Tính toán lượng Calo & Macro (Protein, Carb, Fat)\n- 💳 Tư vấn quyền lợi các gói tập VIP Gold, Diamond\n- 🏋️‍♂️ Hướng dẫn đặt lịch hẹn PT 1-1 và các lớp Group-X\n- 🕒 Giải đáp giờ mở cửa & tiện ích sauna/jacuzzi\n\nBạn muốn tìm hiểu thông tin gì hôm nay?',
      timestamp: new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }),
      suggestions: [
        'Lịch tập tăng cơ 4 ngày/tuần',
        'Cách tính Calo để giảm mỡ',
        'Gói tập nào tối ưu nhất?',
        'Hướng dẫn đặt lịch PT 1-1',
        'Giờ mở cửa và quy định sàn tập'
      ]
    }
  ]);

  isTyping = signal(false);

  sendMessage(userText: string) {
    if (!userText.trim()) return;

    const time = new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
    const userMsg: ChatMessage = {
      id: 'usr-' + Date.now(),
      sender: 'user',
      text: userText,
      timestamp: time
    };

    this.messages.update(prev => [...prev, userMsg]);
    this.isTyping.set(true);

    // Simulate smart AI response thinking delay
    setTimeout(() => {
      const botResponse = this.generateResponse(userText);
      const botMsg: ChatMessage = {
        id: 'bot-' + Date.now(),
        sender: 'bot',
        text: botResponse.text,
        timestamp: new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }),
        suggestions: botResponse.suggestions,
        quickActions: botResponse.quickActions
      };
      this.messages.update(prev => [...prev, botMsg]);
      this.isTyping.set(false);
    }, 700);
  }

  private generateResponse(prompt: string): {
    text: string;
    suggestions?: string[];
    quickActions?: { label: string; action: string; payload?: any }[];
  } {
    const textLower = prompt.toLowerCase();

    if (textLower.includes('tăng cơ') || textLower.includes('lịch tập') || textLower.includes('4 ngày')) {
      return {
        text: `💪 **Lịch Tập Upper / Lower (4 Ngày/Tuần) Tối Ưu Tăng Cơ:**\n\n- **Thứ Hai: Upper A (Thân Trên Nặng)**\n  • Barbell Bench Press (Đẩy ngực phẳng): 4 x 6-8 reps\n  • Barbell Bent-Over Row (Kéo lưng): 4 x 8 reps\n  • Overhead Shoulder Press (Đẩy vai): 3 x 8-10 reps\n  • Biceps Curl & Triceps Pushdown: 3 x 12 reps\n\n- **Thứ Ba: Lower A (Thân Dưới Sức Mạnh)**\n  • Barbell Back Squat: 4 x 6-8 reps\n  • Romanian Deadlift (RDL): 3 x 8-10 reps\n  • Leg Press 45 độ: 3 x 12 reps\n  • Standing Calf Raise: 4 x 15 reps\n\n- **Thứ Năm: Upper B (Kích Thích Phì Đại)**\n  • Incline Dumbbell Press (Ngực trên): 4 x 10-12 reps\n  • Lat Pulldown (Kéo xô rộng tay): 4 x 10-12 reps\n  • Dumbbell Lateral Raise: 4 x 15 reps\n\n- **Thứ Sáu: Lower B (Đùi sau & Mông)**\n  • Bulgarian Split Squat: 3 x 10 reps/chân\n  • Leg Curl Máy nằm: 4 x 12 reps\n  • Hip Thrust Kháng lực: 4 x 10-12 reps\n\n💡 *Tip: Nghỉ giữa hiệp 90 - 120s với bài Compound, 60s với bài cô lập.*`,
        suggestions: ['Cách tính Calo để giảm mỡ', 'Hướng dẫn đặt lịch PT 1-1', 'Gợi ý thực phẩm giàu Protein'],
        quickActions: [
          { label: '🏋️‍♂️ Đặt lịch tập với HLV ngay', action: 'NAVIGATE', payload: '/member/booking' }
        ]
      };
    }

    if (textLower.includes('calo') || textLower.includes('giảm mỡ') || textLower.includes('dinh dưỡng') || textLower.includes('protein')) {
      return {
        text: `🥗 **Công Thức Tính Calo Giảm Mỡ Khoa Học Chuẩn Y Khoa:**\n\n1. **Tính TDEE (Tổng năng lượng tiêu thụ/ngày):**\n   • BMR (Năng lượng nền) ≈ Cân nặng (kg) × 22 - 24\n   • TDEE = BMR × Chỉ số vận động (1.4 - 1.6 nếu tập gym 3-5 buổi/tuần)\n\n2. **Tạo thâm hụt Calorie Deficit:**\n   • Giảm **300 - 500 kcal** so với TDEE mỗi ngày để giảm 0.4 - 0.7kg mỡ/tuần an toàn không mất cơ.\n\n3. **Phân bổ Tỷ lệ Macro lý tưởng:**\n   • **Protein (Đạm):** 1.8g - 2.2g / kg trọng lượng cơ thể (giữ cơ tối đa).\n   • **Fat (Chất béo tốt):** 0.8g - 1g / kg (ổn định hormone, khớp).\n   • **Carb (Tinh bột phức hợp):** Chiếm phần calo còn lại (khoai lang, yến mạch, gạo lứt).\n\n🎯 *Ví dụ: Bạn nặng 70kg, mục tiêu calo giảm mỡ khoảng 1.800 - 2.000 kcal/ngày, nạp ~140g Protein.*`,
        suggestions: ['Lịch tập tăng cơ 4 ngày/tuần', 'Gói tập nào tối ưu nhất?', 'Đo chỉ số InBody ở đâu?'],
        quickActions: [
          { label: '📊 Xem chỉ số InBody của bạn', action: 'NAVIGATE', payload: '/portal/dashboard' }
        ]
      };
    }

    if (textLower.includes('gói') || textLower.includes('giá') || textLower.includes('học phí') || textLower.includes('khuyến mãi')) {
      return {
        text: `🏆 **Bảng Gói Tập Nổi Bật Tại Apex Gym:**\n\n1. **Standard Gym Fit (3 Tháng):** 2.400.000đ\n   • Tập không giới hạn thiết bị tạ & cardio.\n\n2. **VIP Silver Pass (6 Tháng):** 4.900.000đ\n   • Bao gồm phòng xông hơi Sauna & lớp Group-X Yoga.\n\n3. **VIP Gold Athletics (12 Tháng - Gói Được Chọn Nhiều Nhất):** 8.900.000đ\n   • Tặng ngay **10 buổi PT 1-1** (trị giá 5.000.000đ)\n   • Sử dụng toàn chuỗi cơ sở & bể sục Jacuzzi\n   • Được dẫn 1 người bạn vào cuối tuần\n\n4. **Diamond Black All-Access (24 Tháng):** 15.900.000đ\n   • Tặng 25 buổi PT + Tủ đồ riêng + VIP Lounge.\n\n💳 *Đặc biệt: Hỗ trợ quét mã VietQR và trả góp 0% lãi suất tức thì.*`,
        suggestions: ['Thanh toán trực tuyến VietQR', 'Hướng dẫn đặt lịch PT 1-1', 'Các lớp Group-X có gì?'],
        quickActions: [
          { label: '💳 Mua gói / Gia hạn trực tuyến', action: 'NAVIGATE', payload: '/member/payment' },
          { label: '📋 Xem chi tiết các gói tập', action: 'NAVIGATE', payload: '/admin/packages' }
        ]
      };
    }

    if (textLower.includes('pt') || textLower.includes('huấn luyện viên') || textLower.includes('đặt lịch') || textLower.includes('lớp')) {
      return {
        text: `📅 **Hướng Dẫn Đặt Lịch Huấn Luyện Viên PT & Lớp Học:**\n\n1. **Đặt lịch Huấn luyện viên PT 1-1:**\n   • Chọn mục **"Đặt Lịch Tập"** trên menu\n   • Chọn Huấn luyện viên bạn muốn (Coach Kevin, Coach Dragon, Master Hương...)\n   • Chọn ngày và khung giờ trống (1 giờ/buổi)\n   • Ghi chú mục tiêu tập luyện (Ngực, Đùi, Lưng, Giảm mỡ)\n   • Nhấn **"Xác Nhận Đặt Lịch"** - Hệ thống sẽ gửi thông báo đến HLV ngay lập tức.\n\n2. **Đăng ký Lớp Group-X (Yoga, HIIT, Boxing):**\n   • Chọn lớp học mong muốn trong thời khóa biểu tuần\n   • Bấm **"Đăng ký tham gia"** để giữ chỗ thảm/bao cát.\n\n⚠️ *Lưu ý: Bạn có thể hủy hoặc dời lịch trước 2 tiếng so với giờ bắt đầu mà không bị trừ buổi.*`,
        suggestions: ['Xem danh sách Huấn luyện viên', 'Lịch các lớp học tuần này', 'Xem lịch sử các buổi tập'],
        quickActions: [
          { label: '🗓️ Chuyển đến màn hình Đặt Lịch', action: 'NAVIGATE', payload: '/member/booking' }
        ]
      };
    }

    if (textLower.includes('giờ') || textLower.includes('mở cửa') || textLower.includes('địa chỉ') || textLower.includes('tiện ích') || textLower.includes('sauna')) {
      return {
        text: `📍 **Thông Tin Vận Hành & Tiện Ích Apex Gym:**\n\n- ⏰ **Giờ mở cửa:**\n  • Thứ Hai - Thứ Bảy: **05:30 - 22:30**\n  • Chủ Nhật & Ngày Lễ: **06:30 - 21:30**\n\n- 🏢 **Địa chỉ:** Apex Flagship Tầng 3-4, Apex Center, Q.1, TP.HCM.\n\n- 🌟 **Tiện ích miễn phí đi kèm:**\n  • Nước uống ion kiềm & trà thảo mộc\n  • Khăn tập sợi bông cao cấp tại quầy\n  • Phòng tắm nóng lạnh áp lực cao, dầu gội sữa tắm hữu cơ\n  • Khu xông hơi khô Đá Muối Himalaya & Xông ướt Thảo mộc\n  • Wifi tốc độ cao và bãi đỗ xe ô tô/xe máy có bảo vệ 24/7.`,
        suggestions: ['Gói tập nào tối ưu nhất?', 'Cách quét mã QR check-in', 'Lịch tập tăng cơ 4 ngày/tuần']
      };
    }

    // Default response
    return {
      text: `Apex AI ghi nhận câu hỏi của bạn: "${prompt}".\n\nĐể hỗ trợ bạn tốt nhất, bạn có thể chọn nhanh một trong các chủ đề phổ biến dưới đây hoặc liên hệ trực tiếp quầy Lễ Tân tại Hotline: **1900 8821** nhé!`,
      suggestions: [
        'Lịch tập tăng cơ 4 ngày/tuần',
        'Cách tính Calo để giảm mỡ',
        'Gói tập nào tối ưu nhất?',
        'Hướng dẫn đặt lịch PT 1-1',
        'Thanh toán trực tuyến VietQR'
      ]
    };
  }
}
