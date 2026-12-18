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

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export type AccountStatus = 'ACTIVE' | 'LOCKED';
export type GenderType = 'MALE' | 'FEMALE' | 'OTHER';
export type EmployeeShift = 'MORNING' | 'AFTERNOON' | 'EVENING' | 'FULL_TIME';
export type EmployeeStatus = 'ACTIVE' | 'ON_LEAVE' | 'TERMINATED';
export type MemberStatus = 'ACTIVE' | 'INACTIVE' | 'SUSPENDED';
export type PackageCategory = 'BASIC' | 'SILVER' | 'GOLD' | 'DIAMOND' | 'PT_ONLY';
export type PackageStatus = 'ACTIVE' | 'INACTIVE';
export type MembershipStatus = 'PENDING' | 'ACTIVE' | 'EXPIRED' | 'CANCELLED';
export type RoomType = 'GYM_FLOOR' | 'YOGA' | 'BOXING' | 'CYCLING' | 'SAUNA' | 'PT_VIP' | 'OTHER';
export type RoomStatus = 'ACTIVE' | 'MAINTENANCE' | 'INACTIVE';
export type TrainerStatus = 'ACTIVE' | 'ON_LEAVE' | 'INACTIVE';
export type ScheduleStatus = 'SCHEDULED' | 'CANCELLED' | 'COMPLETED';
export type ScheduleIntensity = 'LOW' | 'MEDIUM' | 'HIGH' | 'EXTREME';
export type BookingStatus = 'BOOKED' | 'CANCELLED' | 'COMPLETED' | 'NO_SHOW';
export type PaymentMethod = 'MB_BANK' | 'CASH' | 'BANK_TRANSFER' | 'VIETQR';
export type PaymentStatus = 'PENDING' | 'SUCCESS' | 'FAILED' | 'EXPIRED' | 'REVIEW_REQUIRED' | 'REFUNDED';
export type CheckInMethod = 'QR' | 'MANUAL';
export type CheckInStatus = 'CHECKED_IN' | 'CHECKED_OUT' | 'DENIED';

export interface LinkedAccountInfo {
  userId: number;
  email: string;
  role: UserRole;
  status: AccountStatus;
}

export interface UserDto {
  id: number;
  email: string;
  fullName: string;
  phone: string | null;
  avatarUrl: string | null;
  role: UserRole;
  status: AccountStatus;
  lastLoginAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface EmployeeDto {
  id: number;
  employeeCode: string;
  fullName: string;
  email: string;
  phone: string | null;
  gender: GenderType | null;
  dateOfBirth: string | null;
  address: string | null;
  position: string | null;
  shift: EmployeeShift | null;
  salary: number | null;
  hireDate: string | null;
  status: EmployeeStatus;
  notes: string | null;
  createdAt: string;
  updatedAt: string;
  account: LinkedAccountInfo;
}

export interface MemberDto {
  id: number;
  memberCode: string;
  fullName: string;
  email: string;
  phone: string | null;
  gender: GenderType | null;
  dateOfBirth: string | null;
  address: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  heightCm: number | null;
  weightKg: number | null;
  joinDate: string;
  status: MemberStatus;
  notes: string | null;
  hasActiveMembership: boolean;
  totalMemberships: number;
  createdAt: string;
  updatedAt: string;
  account: LinkedAccountInfo;
}

export interface PackageDto {
  id: number;
  code: string;
  name: string;
  description: string | null;
  benefits: string[];
  price: number;
  originalPrice: number | null;
  durationDays: number;
  durationMonths: number;
  category: PackageCategory | null;
  ptSessionsIncluded: number;
  allowSauna: boolean;
  allowGuests: boolean;
  popular: boolean;
  status: PackageStatus;
  createdAt: string;
  updatedAt: string;
}

export interface MembershipDto {
  id: number;
  memberId: number;
  memberCode: string;
  memberName: string;
  memberEmail: string;
  packageId: number;
  packageCode: string;
  packageName: string;
  durationDays: number;
  durationMonths: number;
  priceAtPurchase: number;
  startDate: string | null;
  endDate: string | null;
  status: MembershipStatus;
  renewedFromId: number | null;
  activatedAt: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  notes: string | null;
  validForUse: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface RoomDto {
  id: number;
  code: string;
  name: string;
  roomType: RoomType | null;
  description: string | null;
  capacity: number;
  equipmentCount: number | null;
  equipmentHighlights: string[];
  status: RoomStatus;
  createdAt: string;
  updatedAt: string;
}

export interface TrainerDto {
  id: number;
  code: string;
  fullName: string;
  nickname: string | null;
  phone: string | null;
  email: string | null;
  specialties: string[];
  certifications: string[];
  bio: string | null;
  experienceYears: number | null;
  hourlyRate: number | null;
  avatarUrl: string | null;
  status: TrainerStatus;
  createdAt: string;
  updatedAt: string;
}

export interface TrainerScheduleItemDto {
  scheduleId: number;
  title: string;
  roomName: string;
  startTime: string;
  endTime: string;
  capacity: number;
  bookedCount: number;
  status: ScheduleStatus;
}

export interface ScheduleDto {
  id: number;
  title: string;
  category: string | null;
  intensity: ScheduleIntensity | null;
  description: string | null;
  roomId: number;
  roomCode: string;
  roomName: string;
  trainerId: number | null;
  trainerCode: string | null;
  trainerName: string | null;
  startTime: string;
  endTime: string;
  capacity: number;
  bookedCount: number;
  availableSpots: number;
  status: ScheduleStatus;
  cancelReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface BookingDto {
  id: number;
  bookingCode: string;
  memberId: number;
  memberCode: string;
  memberName: string;
  scheduleId: number;
  scheduleTitle: string;
  roomName: string;
  trainerName: string | null;
  startTime: string;
  endTime: string;
  status: BookingStatus;
  notes: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PaymentDto {
  id: number;
  paymentCode: string;
  membershipId: number;
  membershipStatus: MembershipStatus;
  packageId?: number | null;
  packageName: string;
  memberId: number;
  memberCode: string;
  memberName: string;
  amount: number;
  method: PaymentMethod;
  status: PaymentStatus;
  transferContent: string | null;
  bankCode?: string | null;
  bankAccountNo: string | null;
  bankAccountName?: string | null;
  qrImageUrl: string | null;
  expiresAt: string | null;
  paidAt: string | null;
  provider: string | null;
  providerTransactionId: string | null;
  bankReferenceCode?: string | null;
  receivedAmount: number | null;
  refundAmount: number | null;
  refundedAt: string | null;
  refundReason: string | null;
  failureReason: string | null;
  notes: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface MyQrDto {
  memberCode: string;
  qrPayload: string;
  qrImageBase64: string;
  rotatedAt: string | null;
}

export interface MemberQrDto {
  memberId: number;
  memberCode: string;
  fullName: string;
  checkinToken: string;
  qrPayload: string;
  qrImageBase64: string;
  rotatedAt: string | null;
}

export interface CheckInDto {
  id: number;
  memberId: number;
  memberCode: string;
  memberName: string;
  membershipId: number | null;
  packageName: string | null;
  bookingId: number | null;
  checkInTime: string;
  checkOutTime: string | null;
  method: CheckInMethod;
  status: CheckInStatus;
  allowed: boolean;
  denialReason: string | null;
  createdAt: string;
}

export interface ChatMessageDto {
  id: number;
  sender: 'USER' | 'AI';
  content: string;
  createdAt: string;
}

export interface AiCoachChatResponseDto {
  userMessage: ChatMessageDto;
  aiMessage: ChatMessageDto;
}

export interface DashboardStatisticsDto {
  membershipGrowth?: { month: string; count: number }[];
  topTrainers?: {
    id: number;
    fullName: string;
    specialties: string | null;
    experienceYears: number;
    classCount: number;
    bookedTotal: number;
    capacity: number;
  }[];
  role: UserRole;
  admin: {
    totalMembers: number;
    activeMembers: number;
    activeMemberships: number;
    expiredMemberships: number;
    totalRevenue: number;
    monthlyRevenue: number;
    totalCheckIns: number;
    todayCheckIns: number;
    totalSchedules: number;
    upcomingSchedules: number;
    roomUtilizationRate: number;
  } | null;
  employee: {
    totalMembers: number;
    activeMembers: number;
    todaySchedulesCount: number;
    upcomingSchedulesCount: number;
    todayCheckInsCount: number;
    currentlyCheckedInCount: number;
    todaySchedules: ScheduleDto[];
    recentCheckIns: CheckInDto[];
  } | null;
  member: {
    memberCode: string;
    memberStatus: MemberStatus;
    activeMembership: MembershipDto | null;
    upcomingBookingsCount: number;
    totalBookingsCount: number;
    totalPaidAmount: number;
    upcomingBookings: BookingDto[];
    recentPayments: PaymentDto[];
  } | null;
}

export interface RevenueStatisticsDto {
  totalRevenue: number;
  currentMonthRevenue: number;
  previousMonthRevenue: number;
  totalSuccessfulTransactions: number;
  monthlyBreakdown: {
    year: number;
    month: number;
    revenue: number;
    transactionCount: number;
  }[];
}

export interface MemberStatisticsDto {
  totalMembers: number;
  activeMembers: number;
  inactiveMembers: number;
  suspendedMembers: number;
  activeMemberships: number;
  expiredMemberships: number;
  pendingMemberships: number;
  newMembersThisMonth: number;
}

export interface CheckInStatisticsDto {
  totalSuccessfulCheckIns: number;
  todaySuccessfulCheckIns: number;
  currentlyCheckedIn: number;
  deniedToday: number;
  dailyBreakdown: {
    date: string;
    successfulCount: number;
    deniedCount: number;
  }[];
}
