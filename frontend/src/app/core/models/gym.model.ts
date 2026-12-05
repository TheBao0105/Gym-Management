export type UserRole = 'ADMIN' | 'EMPLOYEE' | 'MEMBER';

export interface User {
  id: string;
  username: string;
  email: string;
  fullName: string;
  role: UserRole;
  phone: string;
  avatar: string;
  avatarUrl?: string;
  status: 'ACTIVE' | 'LOCKED' | 'BLOCKED';
  createdAt: string;
  memberId?: string;
  staffId?: string;
}

export interface Staff {
  id: string;
  code: string;
  fullName: string;
  email: string;
  phone: string;
  roleTitle: string; // Quản lý, Lễ tân, HLV Trưởng, Kế toán, Chăm sóc khách hàng
  shift: 'CA_SANG' | 'CA_CHIEU' | 'CA_TOI' | 'FULL_TIME';
  shiftDisplay: string;
  salary: number;
  monthlyTarget: number;
  achievedKpi: number;
  status: 'ACTIVE' | 'ON_LEAVE' | 'TERMINATED';
  joinedDate: string;
  avatar: string;
}

export interface Member {
  id: string;
  code: string; // #APX-8821
  fullName: string;
  email: string;
  phone: string;
  gender: 'NAM' | 'NU' | 'KHAC';
  dob: string;
  address: string;
  packageId: string;
  packageName: string;
  packageType: 'BASIC' | 'SILVER' | 'GOLD' | 'DIAMOND' | 'PT_ONLY';
  startDate: string;
  expiryDate: string;
  remainingPtSessions: number;
  status: 'ACTIVE' | 'EXPIRED' | 'FROZEN';
  avatar: string;
  qrCodeString: string;
  emergencyContact: string;
  emergencyPhone: string;
  notes?: string;
  // InBody stats
  heightCm: number;
  weightKg: number;
  bmi: number;
  bodyFatPct: number;
  muscleMassKg: number;
}

export interface GymPackage {
  id: string;
  name: string;
  code: string;
  durationMonths: number;
  price: number;
  originalPrice?: number;
  category: 'BASIC' | 'SILVER' | 'GOLD' | 'DIAMOND' | 'PT_ONLY';
  description: string;
  features: string[];
  isPopular?: boolean;
  status: 'ACTIVE' | 'INACTIVE';
  ptSessionsIncluded: number;
  allowSauna: boolean;
  allowGuests: boolean;
}

export interface GymRoom {
  id: string;
  code: string;
  name: string;
  type: 'GYM_FLOOR' | 'YOGA' | 'BOXING' | 'CYCLING' | 'SAUNA' | 'PT_VIP';
  capacity: number;
  currentOccupancy: number;
  equipmentCount: number;
  status: 'OPEN' | 'MAINTENANCE' | 'CLEANING';
  managerStaffName: string;
  description: string;
  equipmentHighlights: string[];
}

export interface Trainer {
  id: string;
  code: string;
  fullName: string;
  nickname: string;
  phone: string;
  email: string;
  specialty: string[];
  rating: number;
  reviewCount: number;
  totalClients: number;
  activeSessions: number;
  hourlyRate: number;
  avatar: string;
  bio: string;
  certifications: string[];
  experienceYears: number;
  availableDays: string[];
}

export interface WorkoutClass {
  id: string;
  title: string;
  category: 'HIIT' | 'YOGA' | 'BOXING' | 'SPINNING' | 'PILATES' | 'BODYPUMP';
  roomId: string;
  roomName: string;
  trainerId: string;
  trainerName: string;
  dayOfWeek: string; // 'Thứ Hai', 'Thứ Ba',...
  date?: string;
  startTime: string; // '18:00'
  endTime: string;   // '19:15'
  maxParticipants: number;
  currentParticipants: number;
  intensity: 'LOW' | 'MEDIUM' | 'HIGH' | 'EXTREME';
  status: 'UPCOMING' | 'ONGOING' | 'COMPLETED' | 'CANCELLED';
  description: string;
}

export interface Booking {
  id: string;
  bookingCode: string;
  memberId: string;
  memberName: string;
  memberPhone: string;
  type: 'CLASS' | 'PT_SESSION';
  classId?: string;
  className?: string;
  trainerId?: string;
  trainerName?: string;
  sessionDate: string;
  timeSlot: string;
  status: 'PENDING' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED';
  notes?: string;
  createdAt: string;
}

export interface Invoice {
  id: string;
  invoiceCode: string; // INV-2026-001
  memberId: string;
  memberName: string;
  memberPhone: string;
  packageId?: string;
  packageName: string;
  amount: number;
  discount: number;
  finalAmount: number;
  paymentMethod: 'VIETQR' | 'VNPAY' | 'CASH' | 'POS_CARD' | 'MOMO';
  status: 'PAID' | 'PENDING' | 'REFUNDED';
  paymentDate: string;
  cashierName: string;
  notes?: string;
  transactionRef?: string;
}

export interface AttendanceRecord {
  id: string;
  memberId: string;
  memberCode: string;
  memberName: string;
  memberAvatar: string;
  packageName: string;
  checkInTime: string;
  checkOutTime?: string;
  gate: string; // Cổng A, Cổng B, Cổng VIP
  method: 'QR_SCAN' | 'CARD_TAP' | 'MANUAL';
  status: 'VALID' | 'WARNING' | 'EXPIRED';
  notes?: string;
}

export interface WorkoutLog {
  id: string;
  memberId: string;
  date: string;
  checkInTime: string;
  durationMinutes: number;
  sessionType: string; // Luyện tập tự do, PT 1-1, Lớp Yoga, HIIT
  trainerName?: string;
  caloriesBurned: number;
  exercises: { name: string; sets: number; reps: string; weightKg?: number }[];
  rating?: number;
  coachFeedback?: string;
}

export interface ChatMessage {
  id: string;
  sender: 'user' | 'bot' | 'system';
  text: string;
  timestamp: string;
  suggestions?: string[];
  quickActions?: { label: string; action: string; payload?: any }[];
}
