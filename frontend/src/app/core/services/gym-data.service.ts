import { Injectable, signal, computed } from '@angular/core';
import {
  User,
  Staff,
  Member,
  GymPackage,
  GymRoom,
  Trainer,
  WorkoutClass,
  Booking,
  Invoice,
  AttendanceRecord,
  WorkoutLog
} from '../models/gym.model';

@Injectable({
  providedIn: 'root'
})
export class GymDataService {
  private readonly STORAGE_PREFIX = 'apex_gym_';

  // Signals for state
  users = signal<User[]>([]);
  staffList = signal<Staff[]>([]);
  members = signal<Member[]>([]);
  packages = signal<GymPackage[]>([]);
  rooms = signal<GymRoom[]>([]);
  trainers = signal<Trainer[]>([]);
  classes = signal<WorkoutClass[]>([]);
  bookings = signal<Booking[]>([]);
  invoices = signal<Invoice[]>([]);
  attendances = signal<AttendanceRecord[]>([]);
  workoutLogs = signal<WorkoutLog[]>([]);

  // Computed signals
  activeMembersCount = computed(() => this.members().filter(m => m.status === 'ACTIVE').length);
  todayCheckinsCount = computed(() => this.attendances().length);
  totalRevenue = computed(() => 
    this.invoices()
      .filter(i => i.status === 'PAID')
      .reduce((sum, i) => sum + i.finalAmount, 0)
  );

  constructor() {
    this.loadInitialData();
  }

  private loadInitialData() {
    this.users.set(this.getOrSet('users', this.getMockUsers()));
    this.staffList.set(this.getOrSet('staff', this.getMockStaff()));
    this.members.set(this.getOrSet('members', this.getMockMembers()));
    this.packages.set(this.getOrSet('packages', this.getMockPackages()));
    this.rooms.set(this.getOrSet('rooms', this.getMockRooms()));
    this.trainers.set(this.getOrSet('trainers', this.getMockTrainers()));
    this.classes.set(this.getOrSet('classes', this.getMockClasses()));
    this.bookings.set(this.getOrSet('bookings', this.getMockBookings()));
    this.invoices.set(this.getOrSet('invoices', this.getMockInvoices()));
    this.attendances.set(this.getOrSet('attendances', this.getMockAttendances()));
    this.workoutLogs.set(this.getOrSet('workout_logs', this.getMockWorkoutLogs()));
  }

  private getOrSet<T>(key: string, defaultValue: T): T {
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        const saved = localStorage.getItem(this.STORAGE_PREFIX + key);
        if (saved) {
          return JSON.parse(saved);
        }
        localStorage.setItem(this.STORAGE_PREFIX + key, JSON.stringify(defaultValue));
      }
    } catch (e) {
      console.warn('Storage not available', e);
    }
    return defaultValue;
  }

  private save<T>(key: string, data: T) {
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        localStorage.setItem(this.STORAGE_PREFIX + key, JSON.stringify(data));
      }
    } catch (e) {
      console.warn('Could not save to storage', e);
    }
  }

  // ================= USERS / ACCOUNTS =================
  addUser(user: Omit<User, 'id' | 'createdAt'>): User {
    const newUser: User = {
      ...user,
      id: 'USR-' + Math.floor(1000 + Math.random() * 9000),
      createdAt: new Date().toISOString().split('T')[0]
    };
    const updated = [newUser, ...this.users()];
    this.users.set(updated);
    this.save('users', updated);
    return newUser;
  }

  updateUser(id: string, updates: Partial<User>) {
    const updated = this.users().map(u => u.id === id ? { ...u, ...updates } : u);
    this.users.set(updated);
    this.save('users', updated);
  }

  toggleUserStatus(id: string) {
    const updated = this.users().map(u => {
      if (u.id === id) {
        return { ...u, status: u.status === 'ACTIVE' ? 'BLOCKED' : 'ACTIVE' } as User;
      }
      return u;
    });
    this.users.set(updated);
    this.save('users', updated);
  }

  deleteUser(id: string) {
    const updated = this.users().filter(u => u.id !== id);
    this.users.set(updated);
    this.save('users', updated);
  }

  // ================= STAFF =================
  addStaff(staff: Omit<Staff, 'id'>): Staff {
    const newStaff: Staff = {
      ...staff,
      id: 'STF-' + Math.floor(100 + Math.random() * 900)
    };
    const updated = [newStaff, ...this.staffList()];
    this.staffList.set(updated);
    this.save('staff', updated);
    return newStaff;
  }

  updateStaff(id: string, updates: Partial<Staff>) {
    const updated = this.staffList().map(s => s.id === id ? { ...s, ...updates } : s);
    this.staffList.set(updated);
    this.save('staff', updated);
  }

  deleteStaff(id: string) {
    const updated = this.staffList().filter(s => s.id !== id);
    this.staffList.set(updated);
    this.save('staff', updated);
  }

  // ================= MEMBERS =================
  addMember(member: Omit<Member, 'id' | 'code' | 'qrCodeString'>): Member {
    const randomCode = 'APX-' + Math.floor(1000 + Math.random() * 9000);
    const newMember: Member = {
      ...member,
      id: 'MEM-' + Date.now().toString().slice(-6),
      code: randomCode,
      qrCodeString: `APEX_MEMBER_${randomCode}`
    };
    const updated = [newMember, ...this.members()];
    this.members.set(updated);
    this.save('members', updated);
    return newMember;
  }

  updateMember(id: string, updates: Partial<Member>) {
    const updated = this.members().map(m => m.id === id ? { ...m, ...updates } : m);
    this.members.set(updated);
    this.save('members', updated);
  }

  renewMemberPackage(memberId: string, packageId: string, monthsToAdd: number) {
    const pkg = this.packages().find(p => p.id === packageId);
    if (!pkg) return;

    const updated = this.members().map(m => {
      if (m.id === memberId) {
        const curExp = new Date(m.expiryDate > new Date().toISOString() ? m.expiryDate : new Date());
        curExp.setMonth(curExp.getMonth() + monthsToAdd);
        return {
          ...m,
          packageId: pkg.id,
          packageName: pkg.name,
          packageType: pkg.category,
          expiryDate: curExp.toISOString().split('T')[0],
          remainingPtSessions: m.remainingPtSessions + pkg.ptSessionsIncluded,
          status: 'ACTIVE'
        } as Member;
      }
      return m;
    });
    this.members.set(updated);
    this.save('members', updated);
  }

  freezeMemberCard(memberId: string) {
    const updated = this.members().map(m => {
      if (m.id === memberId) {
        const newStatus = m.status === 'FROZEN' ? 'ACTIVE' : 'FROZEN';
        return { ...m, status: newStatus } as Member;
      }
      return m;
    });
    this.members.set(updated);
    this.save('members', updated);
  }

  deleteMember(id: string) {
    const updated = this.members().filter(m => m.id !== id);
    this.members.set(updated);
    this.save('members', updated);
  }

  // ================= PACKAGES =================
  addPackage(pkg: Omit<GymPackage, 'id'>): GymPackage {
    const newPkg: GymPackage = {
      ...pkg,
      id: 'PKG-' + Date.now().toString().slice(-4)
    };
    const updated = [...this.packages(), newPkg];
    this.packages.set(updated);
    this.save('packages', updated);
    return newPkg;
  }

  updatePackage(id: string, updates: Partial<GymPackage>) {
    const updated = this.packages().map(p => p.id === id ? { ...p, ...updates } : p);
    this.packages.set(updated);
    this.save('packages', updated);
  }

  deletePackage(id: string) {
    const updated = this.packages().filter(p => p.id !== id);
    this.packages.set(updated);
    this.save('packages', updated);
  }

  // ================= ROOMS =================
  addRoom(room: Omit<GymRoom, 'id'>): GymRoom {
    const newRoom: GymRoom = {
      ...room,
      id: 'ROM-' + Date.now().toString().slice(-4)
    };
    const updated = [...this.rooms(), newRoom];
    this.rooms.set(updated);
    this.save('rooms', updated);
    return newRoom;
  }

  updateRoom(id: string, updates: Partial<GymRoom>) {
    const updated = this.rooms().map(r => r.id === id ? { ...r, ...updates } : r);
    this.rooms.set(updated);
    this.save('rooms', updated);
  }

  deleteRoom(id: string) {
    const updated = this.rooms().filter(r => r.id !== id);
    this.rooms.set(updated);
    this.save('rooms', updated);
  }

  // ================= TRAINERS =================
  addTrainer(trainer: Omit<Trainer, 'id'>): Trainer {
    const newTrainer: Trainer = {
      ...trainer,
      id: 'TRN-' + Date.now().toString().slice(-4)
    };
    const updated = [newTrainer, ...this.trainers()];
    this.trainers.set(updated);
    this.save('trainers', updated);
    return newTrainer;
  }

  updateTrainer(id: string, updates: Partial<Trainer>) {
    const updated = this.trainers().map(t => t.id === id ? { ...t, ...updates } : t);
    this.trainers.set(updated);
    this.save('trainers', updated);
  }

  deleteTrainer(id: string) {
    const updated = this.trainers().filter(t => t.id !== id);
    this.trainers.set(updated);
    this.save('trainers', updated);
  }

  // ================= CLASSES =================
  addClass(workoutClass: Omit<WorkoutClass, 'id'>): WorkoutClass {
    const newClass: WorkoutClass = {
      ...workoutClass,
      id: 'CLS-' + Date.now().toString().slice(-4)
    };
    const updated = [...this.classes(), newClass];
    this.classes.set(updated);
    this.save('classes', updated);
    return newClass;
  }

  updateClass(id: string, updates: Partial<WorkoutClass>) {
    const updated = this.classes().map(c => c.id === id ? { ...c, ...updates } : c);
    this.classes.set(updated);
    this.save('classes', updated);
  }

  deleteClass(id: string) {
    const updated = this.classes().filter(c => c.id !== id);
    this.classes.set(updated);
    this.save('classes', updated);
  }

  // ================= BOOKINGS =================
  createBooking(booking: Omit<Booking, 'id' | 'bookingCode' | 'createdAt'>): Booking {
    const code = 'BK-' + Math.floor(10000 + Math.random() * 90000);
    const newBooking: Booking = {
      ...booking,
      id: 'BKG-' + Date.now().toString().slice(-5),
      bookingCode: code,
      createdAt: new Date().toISOString()
    };
    const updated = [newBooking, ...this.bookings()];
    this.bookings.set(updated);
    this.save('bookings', updated);

    // If it's a class booking, increase participants
    if (booking.type === 'CLASS' && booking.classId) {
      this.classes.update(list =>
        list.map(c => c.id === booking.classId ? { ...c, currentParticipants: Math.min(c.maxParticipants, c.currentParticipants + 1) } : c)
      );
    }

    return newBooking;
  }

  updateBookingStatus(id: string, status: Booking['status']) {
    const updated = this.bookings().map(b => b.id === id ? { ...b, status } : b);
    this.bookings.set(updated);
    this.save('bookings', updated);
  }

  // ================= INVOICES & PAYMENTS =================
  createInvoice(inv: Omit<Invoice, 'id' | 'invoiceCode' | 'paymentDate'>): Invoice {
    const newInvoice: Invoice = {
      ...inv,
      id: 'INV-' + Date.now().toString().slice(-5),
      invoiceCode: 'INV-2026-' + Math.floor(1000 + Math.random() * 9000),
      paymentDate: new Date().toISOString().replace('T', ' ').substring(0, 19)
    };
    const updated = [newInvoice, ...this.invoices()];
    this.invoices.set(updated);
    this.save('invoices', updated);
    return newInvoice;
  }

  markInvoicePaid(id: string, transactionRef?: string) {
    const updated = this.invoices().map(i => {
      if (i.id === id) {
        return {
          ...i,
          status: 'PAID',
          transactionRef: transactionRef || 'NAPAS-' + Math.floor(10000000 + Math.random() * 90000000)
        } as Invoice;
      }
      return i;
    });
    this.invoices.set(updated);
    this.save('invoices', updated);
  }

  // ================= ATTENDANCE / QR CHECK-IN =================
  processCheckIn(inputQuery: string, gate = 'Cổng Chính (Gate A)'): { success: boolean; message: string; record?: AttendanceRecord; member?: Member } {
    const cleanQuery = inputQuery.trim().toUpperCase();
    const member = this.members().find(m => 
      m.code.toUpperCase() === cleanQuery ||
      m.qrCodeString.toUpperCase() === cleanQuery ||
      m.phone.includes(cleanQuery) ||
      m.fullName.toUpperCase().includes(cleanQuery)
    );

    if (!member) {
      return {
        success: false,
        message: `Không tìm thấy hội viên khớp với mã/SĐT: "${inputQuery}"`
      };
    }

    if (member.status === 'FROZEN') {
      return {
        success: false,
        message: `Thẻ hội viên [${member.fullName}] đang bị TẠM ĐÓNG BĂNG/BẢO LƯU. Vui lòng liên hệ quầy lễ tân để kích hoạt lại.`,
        member
      };
    }

    const todayStr = new Date().toISOString().split('T')[0];
    const isExpired = member.expiryDate < todayStr;
    const status: AttendanceRecord['status'] = isExpired ? 'EXPIRED' : (member.status === 'EXPIRED' ? 'EXPIRED' : 'VALID');

    const newRecord: AttendanceRecord = {
      id: 'ATT-' + Date.now().toString().slice(-5),
      memberId: member.id,
      memberCode: member.code,
      memberName: member.fullName,
      memberAvatar: member.avatar,
      packageName: member.packageName,
      checkInTime: new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
      gate,
      method: inputQuery.startsWith('APEX_MEMBER_') ? 'QR_SCAN' : 'MANUAL',
      status,
      notes: isExpired ? 'Gói tập đã hết hạn' : 'Vào sàn hợp lệ'
    };

    const updatedAttendances = [newRecord, ...this.attendances()];
    this.attendances.set(updatedAttendances);
    this.save('attendances', updatedAttendances);

    // Also record workout log for member
    this.recordWorkoutLog({
      memberId: member.id,
      date: todayStr,
      checkInTime: newRecord.checkInTime,
      durationMinutes: 75,
      sessionType: 'Luyện tập thể hình & Tự do',
      caloriesBurned: Math.floor(350 + Math.random() * 250),
      exercises: [
        { name: 'Barbell Bench Press', sets: 4, reps: '10-12', weightKg: 65 },
        { name: 'Incline Dumbbell Press', sets: 3, reps: '12', weightKg: 24 },
        { name: 'Cable Lateral Raise', sets: 4, reps: '15', weightKg: 10 }
      ]
    });

    if (isExpired) {
      return {
        success: false,
        message: `Cảnh báo: Thẻ [${member.fullName}] đã hết hạn vào ngày ${member.expiryDate}. Vui lòng thanh toán gia hạn!`,
        record: newRecord,
        member
      };
    }

    return {
      success: true,
      message: `Check-in THÀNH CÔNG! Chào mừng hội viên ${member.fullName} [${member.packageName}]`,
      record: newRecord,
      member
    };
  }

  // ================= WORKOUT LOGS =================
  recordWorkoutLog(log: Omit<WorkoutLog, 'id'>) {
    const newLog: WorkoutLog = {
      ...log,
      id: 'WKL-' + Date.now().toString().slice(-5)
    };
    const updated = [newLog, ...this.workoutLogs()];
    this.workoutLogs.set(updated);
    this.save('workout_logs', updated);
  }

  getMemberWorkoutLogs(memberId: string): WorkoutLog[] {
    return this.workoutLogs().filter(l => l.memberId === memberId);
  }

  // ================= MOCK DATA INITIALIZERS =================
  private getMockUsers(): User[] {
    return [
      {
        id: 'USR-001',
        username: 'admin',
        email: 'admin@apex.gym',
        fullName: 'Trần Nhật Nam',
        role: 'ADMIN',
        phone: '0908123456',
        avatar: 'TN',
        status: 'ACTIVE',
        createdAt: '2025-01-15'
      },
      {
        id: 'USR-002',
        username: 'staff',
        email: 'staff@apex.gym',
        fullName: 'Lê Thùy Linh',
        role: 'STAFF',
        phone: '0912345678',
        avatar: 'TL',
        status: 'ACTIVE',
        createdAt: '2025-03-10'
      },
      {
        id: 'USR-003',
        username: 'member',
        email: 'member@apex.gym',
        fullName: 'Nguyễn Minh Tâm',
        role: 'MEMBER',
        phone: '0987654321',
        avatar: 'MT',
        status: 'ACTIVE',
        createdAt: '2025-06-01',
        memberId: 'MEM-001'
      },
      {
        id: 'USR-004',
        username: 'staff2',
        email: 'staff.duc@apex.gym',
        fullName: 'Nguyễn Tiến Đức',
        role: 'STAFF',
        phone: '0933221100',
        avatar: 'TD',
        status: 'ACTIVE',
        createdAt: '2025-07-20'
      },
      {
        id: 'USR-005',
        username: 'member2',
        email: 'hoangnam@gmail.com',
        fullName: 'Trần Hoàng Nam',
        role: 'MEMBER',
        phone: '0977889900',
        avatar: 'HN',
        status: 'ACTIVE',
        createdAt: '2025-08-14',
        memberId: 'MEM-002'
      }
    ];
  }

  private getMockStaff(): Staff[] {
    return [
      {
        id: 'STF-101',
        code: 'NV-01',
        fullName: 'Lê Thùy Linh',
        email: 'staff@apex.gym',
        phone: '0912345678',
        roleTitle: 'Trưởng Ca Lễ Tân & CSKH',
        shift: 'CA_SANG',
        shiftDisplay: '06:00 - 14:00',
        salary: 14500000,
        monthlyTarget: 40000000,
        achievedKpi: 38200000,
        status: 'ACTIVE',
        joinedDate: '2024-02-15',
        avatar: 'TL'
      },
      {
        id: 'STF-102',
        code: 'NV-02',
        fullName: 'Nguyễn Tiến Đức',
        email: 'staff.duc@apex.gym',
        phone: '0933221100',
        roleTitle: 'Chuyên Viên Tư Vấn Gói Tập',
        shift: 'CA_CHIEU',
        shiftDisplay: '14:00 - 22:00',
        salary: 13000000,
        monthlyTarget: 60000000,
        achievedKpi: 64500000,
        status: 'ACTIVE',
        joinedDate: '2024-05-10',
        avatar: 'TD'
      },
      {
        id: 'STF-103',
        code: 'NV-03',
        fullName: 'Phạm Hồng Phúc',
        email: 'hongphuc@apex.gym',
        phone: '0944112233',
        roleTitle: 'Kế Toán Vận Hành',
        shift: 'FULL_TIME',
        shiftDisplay: '08:00 - 17:00',
        salary: 16000000,
        monthlyTarget: 0,
        achievedKpi: 0,
        status: 'ACTIVE',
        joinedDate: '2023-11-01',
        avatar: 'HP'
      },
      {
        id: 'STF-104',
        code: 'NV-04',
        fullName: 'Vũ Quốc Bảo',
        email: 'quocbao@apex.gym',
        phone: '0922883311',
        roleTitle: 'Kỹ Thuật Viên Cơ Sở Vật Chất',
        shift: 'CA_SANG',
        shiftDisplay: '06:00 - 14:00',
        salary: 12000000,
        monthlyTarget: 0,
        achievedKpi: 0,
        status: 'ACTIVE',
        joinedDate: '2024-08-01',
        avatar: 'QB'
      }
    ];
  }

  private getMockMembers(): Member[] {
    return [
      {
        id: 'MEM-001',
        code: 'APX-8821',
        fullName: 'Nguyễn Minh Tâm',
        email: 'member@apex.gym',
        phone: '0987654321',
        gender: 'NAM',
        dob: '1996-05-18',
        address: '124 Nguyễn Thị Minh Khai, Q.1, TP.HCM',
        packageId: 'PKG-03',
        packageName: 'VIP Gold Athletics (12 Tháng)',
        packageType: 'GOLD',
        startDate: '2026-01-01',
        expiryDate: '2026-12-31',
        remainingPtSessions: 14,
        status: 'ACTIVE',
        avatar: 'MT',
        qrCodeString: 'APEX_MEMBER_APX-8821',
        emergencyContact: 'Chị Lan (Vợ)',
        emergencyPhone: '0988112233',
        heightCm: 176,
        weightKg: 74.5,
        bmi: 24.0,
        bodyFatPct: 15.8,
        muscleMassKg: 36.2,
        notes: 'Mục tiêu tăng cơ ngực và xô lưng, tập PT 3 buổi/tuần'
      },
      {
        id: 'MEM-002',
        code: 'APX-5412',
        fullName: 'Trần Hoàng Nam',
        email: 'hoangnam@gmail.com',
        phone: '0977889900',
        gender: 'NAM',
        dob: '1998-11-20',
        address: '88 Nam Kỳ Khởi Nghĩa, Q.3, TP.HCM',
        packageId: 'PKG-02',
        packageName: 'VIP Silver Pass (6 Tháng)',
        packageType: 'SILVER',
        startDate: '2026-06-01',
        expiryDate: '2026-11-06', // Sắp hết hạn (<= 3 ngày)
        remainingPtSessions: 2,
        status: 'ACTIVE',
        avatar: 'HN',
        qrCodeString: 'APEX_MEMBER_APX-5412',
        emergencyContact: 'Mẹ',
        emergencyPhone: '0903112233',
        heightCm: 172,
        weightKg: 68.0,
        bmi: 23.0,
        bodyFatPct: 17.5,
        muscleMassKg: 32.4,
        notes: 'Gói sắp hết hạn, đang quan tâm lên đời VIP Gold'
      },
      {
        id: 'MEM-003',
        code: 'APX-7744',
        fullName: 'Lê Thu Thảo',
        email: 'thuthao.le@gmail.com',
        phone: '0938445566',
        gender: 'NU',
        dob: '2000-03-12',
        address: '35 Pasteur, Q.1, TP.HCM',
        packageId: 'PKG-04',
        packageName: 'Diamond Black All-Access (24 Tháng)',
        packageType: 'DIAMOND',
        startDate: '2025-08-01',
        expiryDate: '2027-08-01',
        remainingPtSessions: 28,
        status: 'ACTIVE',
        avatar: 'TT',
        qrCodeString: 'APEX_MEMBER_APX-7744',
        emergencyContact: 'Anh Quân',
        emergencyPhone: '0939112233',
        heightCm: 164,
        weightKg: 52.0,
        bmi: 19.3,
        bodyFatPct: 19.0,
        muscleMassKg: 24.1,
        notes: 'Chăm chỉ tham gia Yoga & Pilates buổi sáng'
      },
      {
        id: 'MEM-004',
        code: 'APX-3319',
        fullName: 'Đoàn Gia Huy',
        email: 'giahuy.doan@outlook.com',
        phone: '0918776655',
        gender: 'NAM',
        dob: '1992-09-05',
        address: '215 Lê Duẩn, Q.1, TP.HCM',
        packageId: 'PKG-01',
        packageName: 'Standard Gym Fit (3 Tháng)',
        packageType: 'BASIC',
        startDate: '2026-02-01',
        expiryDate: '2026-05-01', // Đã hết hạn
        remainingPtSessions: 0,
        status: 'EXPIRED',
        avatar: 'GH',
        qrCodeString: 'APEX_MEMBER_APX-3319',
        emergencyContact: 'Bạn gái',
        emergencyPhone: '0918000999',
        heightCm: 180,
        weightKg: 85.0,
        bmi: 26.2,
        bodyFatPct: 22.0,
        muscleMassKg: 38.0,
        notes: 'Chưa đóng phí gia hạn tháng mới'
      },
      {
        id: 'MEM-005',
        code: 'APX-9902',
        fullName: 'Phạm Bích Ngọc',
        email: 'bichngoc@yahoo.com',
        phone: '0966554433',
        gender: 'NU',
        dob: '1997-07-25',
        address: '42 Võ Thị Sáu, Q.3, TP.HCM',
        packageId: 'PKG-03',
        packageName: 'VIP Gold Athletics (12 Tháng)',
        packageType: 'GOLD',
        startDate: '2026-01-10',
        expiryDate: '2027-01-10',
        remainingPtSessions: 10,
        status: 'FROZEN',
        avatar: 'BN',
        qrCodeString: 'APEX_MEMBER_APX-9902',
        emergencyContact: 'Mẹ',
        emergencyPhone: '0966112233',
        heightCm: 160,
        weightKg: 50.0,
        bmi: 19.5,
        bodyFatPct: 20.5,
        muscleMassKg: 22.5,
        notes: 'Đang bảo lưu thẻ 1 tháng đi công tác Nhật Bản'
      }
    ];
  }

  private getMockPackages(): GymPackage[] {
    return [
      {
        id: 'PKG-01',
        name: 'Standard Gym Fit',
        code: 'FIT-03M',
        durationMonths: 3,
        price: 2400000,
        originalPrice: 2800000,
        category: 'BASIC',
        description: 'Gói tập thể hình tiêu chuẩn, không giới hạn số lượt vào sàn tập gym và máy cardio.',
        features: [
          'Tập luyện không giới hạn khung giờ (06:00 - 22:00)',
          'Sử dụng đầy đủ máy tạ và Cardio Matrix/Technogym',
          'Tủ đồ cá nhân thông minh RFID',
          '01 buổi định hướng tập luyện cùng HLV'
        ],
        isPopular: false,
        status: 'ACTIVE',
        ptSessionsIncluded: 1,
        allowSauna: false,
        allowGuests: false
      },
      {
        id: 'PKG-02',
        name: 'VIP Silver Pass',
        code: 'SLV-06M',
        durationMonths: 6,
        price: 4900000,
        originalPrice: 5800000,
        category: 'SILVER',
        description: 'Tận hưởng toàn diện khu tập tạ, phòng xông hơi ướt/khô Sauna thảo mộc cao cấp.',
        features: [
          'Bao gồm toàn bộ quyền lợi Standard Gym',
          'Miễn phí xông hơi Sauna & Steambath cao cấp',
          'Tham gia tất cả các lớp Group X (Yoga, Zumba, HIIT)',
          '03 buổi tập 1-1 cùng HLV cá nhân (PT)',
          'Khăn tập và nước uống điện giải miễn phí mỗi ngày'
        ],
        isPopular: false,
        status: 'ACTIVE',
        ptSessionsIncluded: 3,
        allowSauna: true,
        allowGuests: false
      },
      {
        id: 'PKG-03',
        name: 'VIP Gold Athletics',
        code: 'GLD-12M',
        durationMonths: 12,
        price: 8900000,
        originalPrice: 11500000,
        category: 'GOLD',
        description: 'Gói tập được yêu thích nhất: Đầy đủ tiện ích thể thao, xông hơi, đo InBody định kỳ và 10 buổi PT.',
        features: [
          'Tập luyện toàn chuỗi Apex Flagship trên toàn quốc',
          'Tặng 10 buổi Huấn luyện viên PT 1-1 trị giá 5.000.000đ',
          'Xông hơi khô/ướt Sauna & Bể sục Jacuzzi nóng lạnh',
          'Đo chỉ số cơ thể InBody 770 chuyên sâu hàng tháng',
          'Được dẫn 1 người bạn đi cùng vào cuối tuần',
          'Khăn tắm, áo choàng, nước ion kiềm không giới hạn'
        ],
        isPopular: true,
        status: 'ACTIVE',
        ptSessionsIncluded: 10,
        allowSauna: true,
        allowGuests: true
      },
      {
        id: 'PKG-04',
        name: 'Diamond Black All-Access',
        code: 'DIA-24M',
        durationMonths: 24,
        price: 15900000,
        originalPrice: 21000000,
        category: 'DIAMOND',
        description: 'Đẳng cấp thượng lưu: Toàn quyền truy cập phòng VIP Lounge, 25 buổi PT và huấn luyện viên dinh dưỡng riêng.',
        features: [
          'Quyền lợi tối thượng toàn hệ thống Apex 24 tháng',
          'Tặng 25 buổi PT cá nhân kèm giáo án dinh dưỡng riêng',
          'Tủ đồ riêng Dedicated VIP Lockers và đỗ xe ô tô miễn phí',
          'Phòng tắm VIP Private Suite kèm dầu tắm thảo dược cao cấp',
          'Bảo lưu thẻ linh hoạt lên tới 180 ngày không tính phí',
          'Tặng bộ quà tặng cao cấp: Túi thể thao Apex, Bình giữ nhiệt'
        ],
        isPopular: false,
        status: 'ACTIVE',
        ptSessionsIncluded: 25,
        allowSauna: true,
        allowGuests: true
      },
      {
        id: 'PKG-05',
        name: 'Gói PT Chuyên Biệt (30 Buổi)',
        code: 'PT-30S',
        durationMonths: 3,
        price: 12000000,
        originalPrice: 15000000,
        category: 'PT_ONLY',
        description: 'Huấn luyện viên cá nhân 1-1 chuyên sâu: Tăng cơ bắp, siết cân giảm mỡ cấp tốc chuẩn y khoa.',
        features: [
          '30 buổi tập 1-1 cùng HLV chứng chỉ quốc tế NASM/ACE',
          'Giáo án thiết kế riêng chuẩn tỷ lệ cơ thể và tiền sử chấn thương',
          'Thực đơn dinh dưỡng Meal Plan chuẩn Macro hàng ngày',
          'Cam kết đạt mục tiêu hình thể theo hợp đồng'
        ],
        isPopular: false,
        status: 'ACTIVE',
        ptSessionsIncluded: 30,
        allowSauna: true,
        allowGuests: false
      }
    ];
  }

  private getMockRooms(): GymRoom[] {
    return [
      {
        id: 'ROM-01',
        code: 'R-FREEWEIGHT',
        name: 'Sàn Tạ Free-Weights & Máy Selectorized',
        type: 'GYM_FLOOR',
        capacity: 90,
        currentOccupancy: 48,
        equipmentCount: 65,
        status: 'OPEN',
        managerStaffName: 'HLV Tuấn Anh',
        description: 'Khu vực tập tạ nặng, ghế Bench Press Eleiko, Dumbbell 2kg - 60kg, Power Rack & Deadlift Platform chuẩn Olympic.',
        equipmentHighlights: ['Power Rack Hammer Strength x4', 'Dumbbell Barbell ZIVA', 'Leg Press 45 Độ', 'Smith Machine x2']
      },
      {
        id: 'ROM-02',
        code: 'R-CARDIO',
        name: 'Khu Vực Cardio & Máy Chạy Tải Cao',
        type: 'GYM_FLOOR',
        capacity: 50,
        currentOccupancy: 26,
        equipmentCount: 38,
        status: 'OPEN',
        managerStaffName: 'Kỹ Thuật Bảo',
        description: 'Trang bị máy chạy bộ Matrix T7xe màn hình cảm ứng kết nối Netflix/Youtube, Máy trượt tuyết StairMaster, Xe đạp gió Concept2.',
        equipmentHighlights: ['Matrix T7xe Treadmills x16', 'StairMaster Gauntlet x6', 'Concept2 Rower x4', 'Assault AirBike x4']
      },
      {
        id: 'ROM-03',
        code: 'R-STUDIO1',
        name: 'Studio Group-X & Yoga Zen Harmony',
        type: 'YOGA',
        capacity: 25,
        currentOccupancy: 18,
        equipmentCount: 30,
        status: 'OPEN',
        managerStaffName: 'HLV Diệu Hương',
        description: 'Sàn gỗ chuyên dụng tiêu âm, ánh sáng điều chỉnh đa sắc độ, trang bị đầy đủ thảm Manduka, bóng Pilates và dây kháng lực.',
        equipmentHighlights: ['Thảm Manduka Pro x30', 'Bóng tập gai gai Swiss Ball', 'Khối gạch bần Yoga Cork', 'Chuông xoay Tây Tạng']
      },
      {
        id: 'ROM-04',
        code: 'R-BOXING',
        name: 'Võ Đài Boxing & Combat Arena',
        type: 'BOXING',
        capacity: 20,
        currentOccupancy: 10,
        equipmentCount: 22,
        status: 'OPEN',
        managerStaffName: 'HLV Trần Long',
        description: 'Sàn đài boxing tiêu chuẩn thi đấu, bao cát đấm bốc Fairtex hạng nặng, găng tay Venum và dụng cụ đỡ đòn Sparring.',
        equipmentHighlights: ['Võ đài Ring 5x5m', 'Bao cát Fairtex Heavy Bag x8', 'Bóng phản xạ Speed Bag x4', 'Găng tay thi đấu Venum']
      },
      {
        id: 'ROM-05',
        code: 'R-SAUNA',
        name: 'Khu Vực Phục Hồi Sauna & Jacuzzi Hydro',
        type: 'SAUNA',
        capacity: 18,
        currentOccupancy: 6,
        equipmentCount: 8,
        status: 'OPEN',
        managerStaffName: 'CSKH Thùy Linh',
        description: 'Phòng xông khô gỗ Thông Phần Lan tỏa hương tinh dầu sả chanh, phòng xông ướt đá tuyết và bể sục Jacuzzi nước ấm 38 độ C.',
        equipmentHighlights: ['Lò xông đá Harvia Thụy Điển', 'Bể Jacuzzi xoáy nước áp lực', 'Bể ngâm lạnh Cold Plunge 12°C']
      }
    ];
  }

  private getMockTrainers(): Trainer[] {
    return [
      {
        id: 'TRN-01',
        code: 'PT-01',
        fullName: 'Nguyễn Tuấn Anh',
        nickname: 'Coach Kevin',
        phone: '0903344556',
        email: 'tuananh.pt@apex.gym',
        specialty: ['Tăng cơ Hypertrophy', 'Thể hình thi đấu Men Physique', 'Sửa dáng & Lệch cơ'],
        rating: 4.9,
        reviewCount: 142,
        totalClients: 85,
        activeSessions: 18,
        hourlyRate: 450000,
        avatar: 'TA',
        bio: '7 năm kinh nghiệm huấn luyện thể hình đỉnh cao. Chứng chỉ quốc tế NASM CPT & CES. Từng đào tạo nhiều VĐV đạt huy chương quốc gia.',
        certifications: ['NASM Certified Personal Trainer', 'NASM Corrective Exercise Specialist', 'Chứng nhận Dinh dưỡng Thể thao ISSN'],
        experienceYears: 7,
        availableDays: ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy']
      },
      {
        id: 'TRN-02',
        code: 'PT-02',
        fullName: 'Trần Long',
        nickname: 'Coach Dragon',
        phone: '0908877665',
        email: 'tranlong.boxing@apex.gym',
        specialty: ['Kickboxing', 'MMA Combat', 'Giảm mỡ cấp tốc HIIT'],
        rating: 4.8,
        reviewCount: 98,
        totalClients: 64,
        activeSessions: 14,
        hourlyRate: 400000,
        avatar: 'TL',
        bio: 'Cựu VĐV Muay Thái & Kickboxing TP.HCM. Phong cách huấn luyện máu lửa, kích thích đốt calo cực đại và phản xạ tự vệ thực chiến.',
        certifications: ['Chứng chỉ Huấn luyện Boxing WBA Pro', 'ACE Certified Personal Trainer'],
        experienceYears: 6,
        availableDays: ['Thứ Ba', 'Thứ Năm', 'Thứ Bảy', 'Chủ Nhật']
      },
      {
        id: 'TRN-03',
        code: 'PT-03',
        fullName: 'Đặng Diệu Hương',
        nickname: 'Master Hương',
        phone: '0919988776',
        email: 'dieuhuong.yoga@apex.gym',
        specialty: ['Hatha Yoga', 'Vinyasa Flow', 'Pilates Core & Giảm đau lưng'],
        rating: 5.0,
        reviewCount: 180,
        totalClients: 110,
        activeSessions: 22,
        hourlyRate: 400000,
        avatar: 'DH',
        bio: 'Tu nghiệp Yoga tại Rishikesh Ấn Độ. Chuyên sâu về hít thở Pranayama, trị liệu cột sống thoái hóa và tăng độ dẻo dai cơ bắp.',
        certifications: ['Yoga Alliance RYT-500 Quốc tế', 'Pilates Reformer Mat Level 2'],
        experienceYears: 8,
        availableDays: ['Thứ Hai', 'Thứ Tư', 'Thứ Sáu', 'Chủ Nhật']
      },
      {
        id: 'TRN-04',
        code: 'PT-04',
        fullName: 'Alex Vũ',
        nickname: 'Coach Alex',
        phone: '0937711223',
        email: 'alexvu@apex.gym',
        specialty: ['Calisthenics', 'Functional Training', 'Cardio đốt mỡ'],
        rating: 4.7,
        reviewCount: 76,
        totalClients: 52,
        activeSessions: 12,
        hourlyRate: 350000,
        avatar: 'AV',
        bio: 'Chuyên gia huấn luyện thể lực chức năng Functional Movement. Giúp học viên tăng sức bền tim mạch, linh hoạt và cơ thể săn chắc.',
        certifications: ['CSCS Sức mạnh & Thể lực', 'CPR/AED Sơ cứu y tế'],
        experienceYears: 5,
        availableDays: ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Sáu']
      }
    ];
  }

  private getMockClasses(): WorkoutClass[] {
    return [
      {
        id: 'CLS-01',
        title: 'HIIT Extreme Burn & Core Conditioning',
        category: 'HIIT',
        roomId: 'ROM-03',
        roomName: 'Studio Group-X',
        trainerId: 'TRN-04',
        trainerName: 'HLV Alex Vũ',
        dayOfWeek: 'Thứ Hai',
        startTime: '18:00',
        endTime: '19:00',
        maxParticipants: 16,
        currentParticipants: 16,
        intensity: 'EXTREME',
        status: 'UPCOMING',
        description: 'Chuỗi bài tập biến tốc cường độ cao kết hợp nhảy bục, tạ kettlebell và gập bụng liên hoàn đốt cháy tới 800 kcal.'
      },
      {
        id: 'CLS-02',
        title: 'Morning Sunset Vinyasa Yoga',
        category: 'YOGA',
        roomId: 'ROM-03',
        roomName: 'Studio Group-X',
        trainerId: 'TRN-03',
        trainerName: 'HLV Diệu Hương',
        dayOfWeek: 'Thứ Ba',
        startTime: '06:30',
        endTime: '07:30',
        maxParticipants: 20,
        currentParticipants: 12,
        intensity: 'MEDIUM',
        status: 'UPCOMING',
        description: 'Khởi đầu ngày mới tràn đầy năng lượng với các chuỗi chào mặt trời, kéo giãn cơ sâu và tĩnh tâm thiền định.'
      },
      {
        id: 'CLS-03',
        title: 'Combat Kickboxing & Sparring Drills',
        category: 'BOXING',
        roomId: 'ROM-04',
        roomName: 'Võ Đài Boxing Arena',
        trainerId: 'TRN-02',
        trainerName: 'HLV Trần Long',
        dayOfWeek: 'Thứ Tư',
        startTime: '19:15',
        endTime: '20:30',
        maxParticipants: 14,
        currentParticipants: 9,
        intensity: 'HIGH',
        status: 'UPCOMING',
        description: 'Tập kỹ thuật đấm Hook, Uppercut kết hợp đá quét Low-kick trên bao cát và ghép cặp phản xạ né đòn thực tế.'
      },
      {
        id: 'CLS-04',
        title: 'Power BodyPump & Barbell Strength',
        category: 'BODYPUMP',
        roomId: 'ROM-03',
        roomName: 'Studio Group-X',
        trainerId: 'TRN-01',
        trainerName: 'HLV Tuấn Anh',
        dayOfWeek: 'Thứ Sáu',
        startTime: '18:30',
        endTime: '19:30',
        maxParticipants: 18,
        currentParticipants: 14,
        intensity: 'HIGH',
        status: 'UPCOMING',
        description: 'Tập cùng thanh đòn tạ theo giai điệu âm nhạc EDM bùng nổ, định hình cơ bắp toàn thân từ ngực, đùi tới bắp tay.'
      }
    ];
  }

  private getMockBookings(): Booking[] {
    return [
      {
        id: 'BKG-001',
        bookingCode: 'BK-89211',
        memberId: 'MEM-001',
        memberName: 'Nguyễn Minh Tâm',
        memberPhone: '0987654321',
        type: 'PT_SESSION',
        trainerId: 'TRN-01',
        trainerName: 'HLV Tuấn Anh',
        sessionDate: '2026-11-04',
        timeSlot: '16:00 - 17:00',
        status: 'CONFIRMED',
        notes: 'Buổi tập Lưng xô & Cầu vai nặng',
        createdAt: '2026-11-02 14:20:00'
      },
      {
        id: 'BKG-002',
        bookingCode: 'BK-54129',
        memberId: 'MEM-002',
        memberName: 'Trần Hoàng Nam',
        memberPhone: '0977889900',
        type: 'CLASS',
        classId: 'CLS-01',
        className: 'HIIT Extreme Burn & Core Conditioning',
        sessionDate: '2026-11-04',
        timeSlot: '18:00 - 19:00',
        status: 'CONFIRMED',
        notes: 'Đã check-in giữ chỗ Studio',
        createdAt: '2026-11-03 09:15:00'
      },
      {
        id: 'BKG-003',
        bookingCode: 'BK-77443',
        memberId: 'MEM-003',
        memberName: 'Lê Thu Thảo',
        memberPhone: '0938445566',
        type: 'CLASS',
        classId: 'CLS-02',
        className: 'Morning Sunset Vinyasa Yoga',
        sessionDate: '2026-11-05',
        timeSlot: '06:30 - 07:30',
        status: 'PENDING',
        notes: 'Yêu cầu giữ thảm Manduka số 08',
        createdAt: '2026-11-03 15:40:00'
      }
    ];
  }

  private getMockInvoices(): Invoice[] {
    return [
      {
        id: 'INV-1001',
        invoiceCode: 'INV-2026-8821',
        memberId: 'MEM-001',
        memberName: 'Nguyễn Minh Tâm',
        memberPhone: '0987654321',
        packageId: 'PKG-03',
        packageName: 'VIP Gold Athletics (12 Tháng)',
        amount: 8900000,
        discount: 500000,
        finalAmount: 8400000,
        paymentMethod: 'VIETQR',
        status: 'PAID',
        paymentDate: '2026-01-01 10:15:20',
        cashierName: 'Lê Thùy Linh',
        notes: 'Khách thanh toán quét mã VietQR ngân hàng VietinBank',
        transactionRef: 'NAPAS-99881122'
      },
      {
        id: 'INV-1002',
        invoiceCode: 'INV-2026-5412',
        memberId: 'MEM-002',
        memberName: 'Trần Hoàng Nam',
        memberPhone: '0977889900',
        packageId: 'PKG-02',
        packageName: 'VIP Silver Pass (6 Tháng)',
        amount: 4900000,
        discount: 0,
        finalAmount: 4900000,
        paymentMethod: 'POS_CARD',
        status: 'PAID',
        paymentDate: '2026-06-01 16:45:00',
        cashierName: 'Nguyễn Tiến Đức',
        notes: 'Quẹt thẻ Visa Techcombank tại quầy',
        transactionRef: 'POS-774411'
      },
      {
        id: 'INV-1003',
        invoiceCode: 'INV-2026-7744',
        memberId: 'MEM-003',
        memberName: 'Lê Thu Thảo',
        memberPhone: '0938445566',
        packageId: 'PKG-04',
        packageName: 'Diamond Black All-Access (24 Tháng)',
        amount: 15900000,
        discount: 1000000,
        finalAmount: 14900000,
        paymentMethod: 'VNPAY',
        status: 'PAID',
        paymentDate: '2025-08-01 11:20:10',
        cashierName: 'Lê Thùy Linh',
        notes: 'Cổng thanh toán trực tuyến VNPay QR',
        transactionRef: 'VNPAY-22334455'
      },
      {
        id: 'INV-1004',
        invoiceCode: 'INV-2026-9905',
        memberId: 'MEM-002',
        memberName: 'Trần Hoàng Nam',
        memberPhone: '0977889900',
        packageId: 'PKG-03',
        packageName: 'Gia Hạn: VIP Gold Athletics (12 Tháng)',
        amount: 8900000,
        discount: 800000,
        finalAmount: 8100000,
        paymentMethod: 'VIETQR',
        status: 'PENDING',
        paymentDate: '2026-11-03 16:00:00',
        cashierName: 'Hệ Thống Trực Tuyến',
        notes: 'Chờ khách hàng quét VietQR trên ứng dụng di động'
      }
    ];
  }

  private getMockAttendances(): AttendanceRecord[] {
    return [
      {
        id: 'ATT-001',
        memberId: 'MEM-001',
        memberCode: 'APX-8821',
        memberName: 'Nguyễn Minh Tâm',
        memberAvatar: 'MT',
        packageName: 'VIP Gold Athletics',
        checkInTime: '17:42:15',
        gate: 'Cổng Chính (Gate A)',
        method: 'QR_SCAN',
        status: 'VALID',
        notes: 'Check-in thành công qua quét camera QR'
      },
      {
        id: 'ATT-002',
        memberId: 'MEM-002',
        memberCode: 'APX-5412',
        memberName: 'Trần Hoàng Nam',
        memberAvatar: 'HN',
        packageName: 'VIP Silver Pass',
        checkInTime: '17:35:00',
        gate: 'Cổng B (Cardio Turnstile)',
        method: 'CARD_TAP',
        status: 'WARNING',
        notes: 'Cảnh báo: Gói tập còn 3 ngày nữa hết hạn'
      },
      {
        id: 'ATT-003',
        memberId: 'MEM-003',
        memberCode: 'APX-7744',
        memberName: 'Lê Thu Thảo',
        memberAvatar: 'TT',
        packageName: 'Diamond Black All-Access',
        checkInTime: '17:30:40',
        gate: 'Cổng VIP Lounge',
        method: 'QR_SCAN',
        status: 'VALID',
        notes: 'Tham gia lớp Yoga chiều'
      }
    ];
  }

  private getMockWorkoutLogs(): WorkoutLog[] {
    return [
      {
        id: 'WKL-01',
        memberId: 'MEM-001',
        date: '2026-11-03',
        checkInTime: '17:42',
        durationMinutes: 75,
        sessionType: 'PT 1-1 cùng HLV Tuấn Anh (Ngực & Tay sau)',
        trainerName: 'HLV Tuấn Anh',
        caloriesBurned: 580,
        exercises: [
          { name: 'Barbell Flat Bench Press', sets: 4, reps: '8-10', weightKg: 85 },
          { name: 'Incline Dumbbell Press', sets: 4, reps: '10-12', weightKg: 30 },
          { name: 'Dips Có Đeo Tạ', sets: 3, reps: '12', weightKg: 15 },
          { name: 'Triceps Rope Pushdown', sets: 4, reps: '15', weightKg: 28 }
        ],
        rating: 5,
        coachFeedback: 'Form đẩy tạ chuẩn xác, lực ngực kích hoạt rất tốt. Cần bổ sung thêm 300ml nước điện giải sau buổi tập.'
      },
      {
        id: 'WKL-02',
        memberId: 'MEM-001',
        date: '2026-11-01',
        checkInTime: '18:10',
        durationMinutes: 65,
        sessionType: 'Luyện tập Lưng xô & Bắp tay trước',
        caloriesBurned: 490,
        exercises: [
          { name: 'Deadlift Chuẩn Olympic', sets: 4, reps: '6-8', weightKg: 110 },
          { name: 'Lat Pulldown Tay Rộng', sets: 4, reps: '12', weightKg: 60 },
          { name: 'Barbell Biceps Curl', sets: 3, reps: '12', weightKg: 32 }
        ],
        rating: 5
      },
      {
        id: 'WKL-03',
        memberId: 'MEM-001',
        date: '2026-10-30',
        checkInTime: '07:15',
        durationMinutes: 50,
        sessionType: 'Cardio chạy dốc & Bụng',
        caloriesBurned: 420,
        exercises: [
          { name: 'Treadmill Incline Run 8%', sets: 1, reps: '25 phút' },
          { name: 'Hanging Leg Raises', sets: 4, reps: '15' },
          { name: 'Plank Giữ', sets: 3, reps: '60 giây' }
        ],
        rating: 4
      }
    ];
  }
}
