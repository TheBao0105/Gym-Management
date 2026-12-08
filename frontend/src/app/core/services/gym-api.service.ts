import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiService } from './api.service';
import {
  AccountStatus,
  AiCoachChatResponseDto,
  BookingDto,
  BookingStatus,
  ChatMessageDto,
  CheckInDto,
  CheckInMethod,
  CheckInStatisticsDto,
  CheckInStatus,
  DashboardStatisticsDto,
  EmployeeDto,
  EmployeeShift,
  EmployeeStatus,
  GenderType,
  MemberDto,
  MemberQrDto,
  MemberStatisticsDto,
  MemberStatus,
  MembershipDto,
  MembershipStatus,
  MyQrDto,
  PackageCategory,
  PackageDto,
  PackageStatus,
  PageResponse,
  PaymentDto,
  PaymentMethod,
  PaymentStatus,
  RevenueStatisticsDto,
  RoomDto,
  RoomStatus,
  RoomType,
  ScheduleDto,
  ScheduleIntensity,
  ScheduleStatus,
  TrainerDto,
  TrainerScheduleItemDto,
  TrainerStatus,
  UserDto
} from '../models/api.models';
import { UserRole } from '../models/gym.model';

@Injectable({
  providedIn: 'root'
})
export class GymApiService {
  private readonly api = inject(ApiService);

  // ===== USERS (ADMIN) =====
  getUsers(params?: { keyword?: string; role?: UserRole; status?: AccountStatus; page?: number; size?: number }): Observable<PageResponse<UserDto>> {
    return this.api.get<PageResponse<UserDto>>('/users', params).pipe(map(r => r.data));
  }
  getUserById(id: number): Observable<UserDto> {
    return this.api.get<UserDto>(`/users/${id}`).pipe(map(r => r.data));
  }
  createUser(body: { fullName: string; email: string; phone?: string; password: string; role: UserRole }): Observable<UserDto> {
    return this.api.post<UserDto>('/users', body).pipe(map(r => r.data));
  }
  updateUser(id: number, body: { fullName: string; phone?: string | null; avatarUrl?: string | null }): Observable<UserDto> {
    return this.api.put<UserDto>(`/users/${id}`, body).pipe(map(r => r.data));
  }
  updateUserStatus(id: number, status: AccountStatus): Observable<UserDto> {
    return this.api.patch<UserDto>(`/users/${id}/status`, { status }).pipe(map(r => r.data));
  }
  updateUserRole(id: number, role: UserRole): Observable<UserDto> {
    return this.api.patch<UserDto>(`/users/${id}/role`, { role }).pipe(map(r => r.data));
  }

  // ===== EMPLOYEES (ADMIN) =====
  getEmployees(params?: { keyword?: string; position?: string; status?: EmployeeStatus; page?: number; size?: number }): Observable<PageResponse<EmployeeDto>> {
    return this.api.get<PageResponse<EmployeeDto>>('/employees', params).pipe(map(r => r.data));
  }
  createEmployee(body: {
    userId?: number;
    fullName?: string;
    email?: string;
    phone?: string;
    password?: string;
    employeeCode?: string;
    gender?: GenderType;
    dateOfBirth?: string;
    address?: string;
    position?: string;
    shift?: EmployeeShift;
    salary?: number;
    hireDate?: string;
    notes?: string;
  }): Observable<EmployeeDto> {
    return this.api.post<EmployeeDto>('/employees', body).pipe(map(r => r.data));
  }
  updateEmployee(id: number, body: {
    fullName: string;
    phone?: string | null;
    gender?: GenderType | null;
    dateOfBirth?: string | null;
    address?: string | null;
    position?: string | null;
    shift?: EmployeeShift | null;
    salary?: number | null;
    hireDate?: string | null;
    notes?: string | null;
  }): Observable<EmployeeDto> {
    return this.api.put<EmployeeDto>(`/employees/${id}`, body).pipe(map(r => r.data));
  }
  updateEmployeeStatus(id: number, status: EmployeeStatus, lockUserAccount?: boolean): Observable<EmployeeDto> {
    return this.api.patch<EmployeeDto>(`/employees/${id}/status`, { status, lockUserAccount }).pipe(map(r => r.data));
  }

  // ===== MEMBERS =====
  getMembers(params?: { keyword?: string; status?: MemberStatus; gender?: GenderType; page?: number; size?: number }): Observable<PageResponse<MemberDto>> {
    return this.api.get<PageResponse<MemberDto>>('/members', params).pipe(map(r => r.data));
  }
  getMemberById(id: number): Observable<MemberDto> {
    return this.api.get<MemberDto>(`/members/${id}`).pipe(map(r => r.data));
  }
  getMyMemberProfile(): Observable<MemberDto> {
    return this.api.get<MemberDto>('/members/me').pipe(map(r => r.data));
  }
  updateMyMemberProfile(body: {
    fullName: string;
    phone?: string | null;
    gender?: GenderType | null;
    dateOfBirth?: string | null;
    address?: string | null;
    emergencyContactName?: string | null;
    emergencyContactPhone?: string | null;
    heightCm?: number | null;
    weightKg?: number | null;
    notes?: string | null;
  }): Observable<MemberDto> {
    return this.api.put<MemberDto>('/members/me', body).pipe(map(r => r.data));
  }
  createMember(body: {
    userId?: number;
    fullName?: string;
    email?: string;
    phone?: string;
    password?: string;
    memberCode?: string;
    gender?: GenderType;
    dateOfBirth?: string;
    address?: string;
    emergencyContactName?: string;
    emergencyContactPhone?: string;
    heightCm?: number;
    weightKg?: number;
    joinDate?: string;
    notes?: string;
  }): Observable<MemberDto> {
    return this.api.post<MemberDto>('/members', body).pipe(map(r => r.data));
  }
  updateMember(id: number, body: {
    fullName: string;
    phone?: string | null;
    gender?: GenderType | null;
    dateOfBirth?: string | null;
    address?: string | null;
    emergencyContactName?: string | null;
    emergencyContactPhone?: string | null;
    heightCm?: number | null;
    weightKg?: number | null;
    notes?: string | null;
  }): Observable<MemberDto> {
    return this.api.put<MemberDto>(`/members/${id}`, body).pipe(map(r => r.data));
  }
  updateMemberStatus(id: number, status: MemberStatus, lockUserAccount?: boolean): Observable<MemberDto> {
    return this.api.patch<MemberDto>(`/members/${id}/status`, { status, lockUserAccount }).pipe(map(r => r.data));
  }
  getMemberQr(id: number): Observable<MemberQrDto> {
    return this.api.get<MemberQrDto>(`/members/${id}/qr`).pipe(map(r => r.data));
  }
  generateMemberQr(id: number): Observable<MemberQrDto> {
    return this.api.post<MemberQrDto>(`/members/${id}/qr/generate`, {}).pipe(map(r => r.data));
  }

  // ===== PACKAGES =====
  getPackages(params?: { keyword?: string; status?: PackageStatus; category?: PackageCategory; page?: number; size?: number }): Observable<PageResponse<PackageDto>> {
    return this.api.get<PageResponse<PackageDto>>('/packages', params).pipe(map(r => r.data));
  }
  createPackage(body: {
    code?: string;
    name: string;
    description?: string;
    benefits?: string[];
    price: number;
    originalPrice?: number;
    durationDays?: number;
    durationMonths?: number;
    category?: PackageCategory;
    ptSessionsIncluded?: number;
    allowSauna?: boolean;
    allowGuests?: boolean;
    popular?: boolean;
  }): Observable<PackageDto> {
    return this.api.post<PackageDto>('/packages', body).pipe(map(r => r.data));
  }
  updatePackage(id: number, body: {
    name: string;
    description?: string | null;
    benefits?: string[];
    price: number;
    originalPrice?: number | null;
    durationDays?: number | null;
    durationMonths?: number | null;
    category?: PackageCategory | null;
    ptSessionsIncluded?: number | null;
    allowSauna?: boolean;
    allowGuests?: boolean;
    popular?: boolean;
  }): Observable<PackageDto> {
    return this.api.put<PackageDto>(`/packages/${id}`, body).pipe(map(r => r.data));
  }
  updatePackageStatus(id: number, status: PackageStatus): Observable<PackageDto> {
    return this.api.patch<PackageDto>(`/packages/${id}/status`, { status }).pipe(map(r => r.data));
  }
  deletePackage(id: number): Observable<void> {
    return this.api.delete<void>(`/packages/${id}`).pipe(map(() => undefined));
  }

  // ===== MEMBERSHIPS =====
  getMemberships(params?: { keyword?: string; memberId?: number; status?: MembershipStatus; page?: number; size?: number }): Observable<PageResponse<MembershipDto>> {
    return this.api.get<PageResponse<MembershipDto>>('/memberships', params).pipe(map(r => r.data));
  }
  getMyMemberships(params?: { status?: MembershipStatus; page?: number; size?: number }): Observable<PageResponse<MembershipDto>> {
    return this.api.get<PageResponse<MembershipDto>>('/memberships/my', params).pipe(map(r => r.data));
  }
  createMembership(body: { memberId?: number; packageId: number; notes?: string }): Observable<MembershipDto> {
    return this.api.post<MembershipDto>('/memberships', body).pipe(map(r => r.data));
  }
  renewMembership(id: number, body?: { packageId?: number; notes?: string }): Observable<MembershipDto> {
    return this.api.put<MembershipDto>(`/memberships/${id}/renew`, body ?? {}).pipe(map(r => r.data));
  }
  cancelMembership(id: number, reason?: string): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>(`/memberships/${id}/cancel`, { reason }).pipe(map(r => r.data));
  }

  // ===== ROOMS =====
  getRooms(params?: { keyword?: string; roomType?: RoomType; status?: RoomStatus; page?: number; size?: number }): Observable<PageResponse<RoomDto>> {
    return this.api.get<PageResponse<RoomDto>>('/rooms', params).pipe(map(r => r.data));
  }
  createRoom(body: {
    code?: string;
    name: string;
    roomType?: RoomType;
    description?: string;
    capacity: number;
    equipmentCount?: number;
    equipmentHighlights?: string[];
  }): Observable<RoomDto> {
    return this.api.post<RoomDto>('/rooms', body).pipe(map(r => r.data));
  }
  updateRoom(id: number, body: {
    name: string;
    roomType?: RoomType | null;
    description?: string | null;
    capacity: number;
    equipmentCount?: number | null;
    equipmentHighlights?: string[];
  }): Observable<RoomDto> {
    return this.api.put<RoomDto>(`/rooms/${id}`, body).pipe(map(r => r.data));
  }
  updateRoomStatus(id: number, status: RoomStatus): Observable<RoomDto> {
    return this.api.patch<RoomDto>(`/rooms/${id}/status`, { status }).pipe(map(r => r.data));
  }
  deleteRoom(id: number): Observable<void> {
    return this.api.delete<void>(`/rooms/${id}`).pipe(map(() => undefined));
  }

  // ===== TRAINERS =====
  getTrainers(params?: { keyword?: string; specialty?: string; status?: TrainerStatus; page?: number; size?: number }): Observable<PageResponse<TrainerDto>> {
    return this.api.get<PageResponse<TrainerDto>>('/trainers', params).pipe(map(r => r.data));
  }
  getTrainerSchedules(id: number): Observable<TrainerScheduleItemDto[]> {
    return this.api.get<TrainerScheduleItemDto[]>(`/trainers/${id}/schedules`).pipe(map(r => r.data));
  }
  createTrainer(body: {
    code?: string;
    fullName: string;
    nickname?: string;
    phone?: string;
    email?: string;
    specialties?: string[];
    certifications?: string[];
    bio?: string;
    experienceYears?: number;
    hourlyRate?: number;
  }): Observable<TrainerDto> {
    return this.api.post<TrainerDto>('/trainers', body).pipe(map(r => r.data));
  }
  updateTrainer(id: number, body: {
    fullName: string;
    nickname?: string | null;
    phone?: string | null;
    email?: string | null;
    specialties?: string[];
    certifications?: string[];
    bio?: string | null;
    experienceYears?: number | null;
    hourlyRate?: number | null;
  }): Observable<TrainerDto> {
    return this.api.put<TrainerDto>(`/trainers/${id}`, body).pipe(map(r => r.data));
  }
  updateTrainerStatus(id: number, status: TrainerStatus): Observable<TrainerDto> {
    return this.api.patch<TrainerDto>(`/trainers/${id}/status`, { status }).pipe(map(r => r.data));
  }
  deleteTrainer(id: number): Observable<void> {
    return this.api.delete<void>(`/trainers/${id}`).pipe(map(() => undefined));
  }

  // ===== SCHEDULES =====
  getSchedules(params?: {
    keyword?: string;
    roomId?: number;
    trainerId?: number;
    status?: ScheduleStatus;
    fromTime?: string;
    toTime?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDir?: string;
  }): Observable<PageResponse<ScheduleDto>> {
    return this.api.get<PageResponse<ScheduleDto>>('/schedules', params).pipe(map(r => r.data));
  }
  createSchedule(body: {
    title: string;
    category?: string;
    intensity?: ScheduleIntensity;
    description?: string;
    roomId: number;
    trainerId?: number | null;
    startTime: string;
    endTime: string;
    capacity: number;
  }): Observable<ScheduleDto> {
    return this.api.post<ScheduleDto>('/schedules', body).pipe(map(r => r.data));
  }
  updateSchedule(id: number, body: {
    title: string;
    category?: string;
    intensity?: ScheduleIntensity;
    description?: string;
    roomId: number;
    trainerId?: number | null;
    startTime: string;
    endTime: string;
    capacity: number;
  }): Observable<ScheduleDto> {
    return this.api.put<ScheduleDto>(`/schedules/${id}`, body).pipe(map(r => r.data));
  }
  cancelSchedule(id: number, reason?: string): Observable<ScheduleDto> {
    return this.api.delete<ScheduleDto>(`/schedules/${id}`).pipe(map(r => r.data));
  }

  // ===== BOOKINGS =====
  getBookings(params?: { keyword?: string; memberId?: number; scheduleId?: number; status?: BookingStatus; page?: number; size?: number }): Observable<PageResponse<BookingDto>> {
    return this.api.get<PageResponse<BookingDto>>('/bookings', params).pipe(map(r => r.data));
  }
  getMyBookings(params?: { status?: BookingStatus; page?: number; size?: number }): Observable<PageResponse<BookingDto>> {
    return this.api.get<PageResponse<BookingDto>>('/bookings/my', params).pipe(map(r => r.data));
  }
  createBooking(body: { memberId?: number; scheduleId: number; notes?: string }): Observable<BookingDto> {
    return this.api.post<BookingDto>('/bookings', body).pipe(map(r => r.data));
  }
  cancelBooking(id: number, reason?: string): Observable<BookingDto> {
    return this.api.patch<BookingDto>(`/bookings/${id}/cancel`, { reason }).pipe(map(r => r.data));
  }
  updateBookingStatus(id: number, status: BookingStatus): Observable<BookingDto> {
    return this.api.patch<BookingDto>(`/bookings/${id}/status`, { status }).pipe(map(r => r.data));
  }

  // ===== PAYMENTS =====
  createQrPayment(body: { membershipId: number; notes?: string }): Observable<PaymentDto> {
    return this.api.post<PaymentDto>('/payments/create-qr', body).pipe(map(r => r.data));
  }
  createDirectPayment(body: {
    membershipId: number;
    method: PaymentMethod;
    confirmedImmediately?: boolean;
    bankTransactionRef?: string;
    notes?: string;
  }): Observable<PaymentDto> {
    return this.api.post<PaymentDto>('/payments/direct', body).pipe(map(r => r.data));
  }
  getPaymentById(id: number): Observable<PaymentDto> {
    return this.api.get<PaymentDto>(`/payments/${id}`).pipe(map(r => r.data));
  }
  getPaymentHistory(params?: { keyword?: string; memberId?: number; membershipId?: number; method?: PaymentMethod; status?: PaymentStatus; page?: number; size?: number }): Observable<PageResponse<PaymentDto>> {
    return this.api.get<PageResponse<PaymentDto>>('/payments/history', params).pipe(map(r => r.data));
  }
  cancelPayment(id: number, reason?: string): Observable<PaymentDto> {
    return this.api.post<PaymentDto>(`/payments/${id}/cancel`, { reason }).pipe(map(r => r.data));
  }
  refundPayment(id: number, body: { refundAmount: number; reason: string; cancelMembership?: boolean }): Observable<PaymentDto> {
    return this.api.post<PaymentDto>(`/payments/${id}/refund`, body).pipe(map(r => r.data));
  }

  // ===== CHECK-IN =====
  getMyQr(): Observable<MyQrDto> {
    return this.api.get<MyQrDto>('/checkin/my-qr').pipe(map(r => r.data));
  }
  rotateMyQr(): Observable<MyQrDto> {
    return this.api.post<MyQrDto>('/checkin/my-qr/rotate', {}).pipe(map(r => r.data));
  }
  scanCheckIn(body: { code: string; method?: CheckInMethod; bookingId?: number }): Observable<CheckInDto> {
    return this.api.post<CheckInDto>('/checkin/scan', body).pipe(map(r => r.data));
  }
  checkOut(id: number): Observable<CheckInDto> {
    return this.api.patch<CheckInDto>(`/checkin/${id}/checkout`, {}).pipe(map(r => r.data));
  }
  getCheckInHistory(params?: { keyword?: string; memberId?: number; status?: CheckInStatus; page?: number; size?: number }): Observable<PageResponse<CheckInDto>> {
    return this.api.get<PageResponse<CheckInDto>>('/checkin/history', params).pipe(map(r => r.data));
  }

  // ===== AI COACH =====
  chatAiCoach(
    message: string,
    context?: { memberId?: number | null; currentRoute?: string | null }
  ): Observable<AiCoachChatResponseDto> {
    return this.api
      .post<AiCoachChatResponseDto>('/ai-coach/chat', {
        message,
        memberId: context?.memberId ?? undefined,
        currentRoute: context?.currentRoute ?? undefined
      })
      .pipe(map(r => r.data));
  }
  getAiCoachHistory(page = 0, size = 30): Observable<PageResponse<ChatMessageDto>> {
    return this.api.get<PageResponse<ChatMessageDto>>('/ai-coach/history', { page, size }).pipe(map(r => r.data));
  }
  clearAiCoachHistory(): Observable<void> {
    return this.api.delete<void>('/ai-coach/history').pipe(map(() => undefined));
  }

  // ===== STATISTICS =====
  getDashboardStats(): Observable<DashboardStatisticsDto> {
    return this.api.get<DashboardStatisticsDto>('/statistics/dashboard').pipe(map(r => r.data));
  }
  getRevenueStats(months = 6): Observable<RevenueStatisticsDto> {
    return this.api.get<RevenueStatisticsDto>('/statistics/revenue', { months }).pipe(map(r => r.data));
  }
  getMemberStats(): Observable<MemberStatisticsDto> {
    return this.api.get<MemberStatisticsDto>('/statistics/members').pipe(map(r => r.data));
  }
  getCheckInStats(days = 7): Observable<CheckInStatisticsDto> {
    return this.api.get<CheckInStatisticsDto>('/statistics/checkins', { days }).pipe(map(r => r.data));
  }
}
