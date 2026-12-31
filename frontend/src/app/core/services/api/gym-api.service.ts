import { DOCUMENT, formatDate } from '@angular/common';
import { DestroyRef, Injectable, inject } from '@angular/core';
import { EMPTY, Observable, catchError, expand, map, of, reduce } from 'rxjs';
import { ApiService } from './api.service';
import {
  AccountStatus,
  AiCoachChatResponseDto,
  BookingDto,
  BookingStatus,
  ChatMessageDto,
  CheckInDto,
  CheckInMember,
  WorkoutSession,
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
  PublicPackage,
  PackageStatus,
  PageResponse,
  PaymentDto,
  SepayStatus,
  PaymentMethod,
  PaymentStatus,
  RevenueStatisticsDto,
  RoomDto,
  RoomStatus,
  RoomType,
  ScheduleDto,
  ScheduleInput,
  ScheduleStatus,
  TrainerDto,
  PtOverview,
  PtSettings,
  TrainerScheduleItemDto,
  TrainerStatus,
  TrainerLevel,
  UserDto,
  UserRole
} from '../../models/api.models';

interface MemberProfileUpdate {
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
}

export interface WorkWindow { id?: number; weekday: number | null; start: string; end: string }
export interface InboxNotice { id: number; message: string; createdAt: string; unread: boolean }
export interface AuditEntry { id: number; actor: string; action: string; occurredAt: string }
export interface GymOperations {
  from: string; through: string; expired: number; renewed: number; eligibleForReturn: number; returned: number; seats: number; reserved: number;
  attended: number; absent: number; sessionPay: number;
  trainers: { id: number; name: string; lessons: number; attended: number; absent: number; sessionPay: number }[];
}

// Spring LocalDateTime expects the local clock time without a UTC offset.
export function toLocalIsoDateTime(date: Date): string {
  return formatDate(date, "yyyy-MM-dd'T'HH:mm:ss", 'en-US');
}

export function hasBookingConfiguration(slot: ScheduleDto): boolean {
  return !slot.personalTraining || (slot.ptBookingReady !== false && slot.ptPackageIds?.length !== 0);
}

export function slotChanged(selected: ScheduleDto, latest: ScheduleDto): boolean {
  return (selected.availableSpots > 0 && latest.availableSpots <= 0) ||
    latest.startTime !== selected.startTime || latest.endTime !== selected.endTime ||
    latest.trainerId !== selected.trainerId || latest.roomId !== selected.roomId ||
    latest.personalTraining !== selected.personalTraining;
}

export function collectPages<T>(fetch: (page: number) => Observable<PageResponse<T>>): Observable<T[]> {
  return fetch(0).pipe(
    expand(res => res.page + 1 < res.totalPages ? fetch(res.page + 1) : EMPTY),
    reduce((items, res) => {
      items.push(...res.content);
      return items;
    }, [] as T[])
  );
}

// Return false while a dialog or request prevents a safe refresh. Keep one pending refresh per view.
export function watchGymChanges(refresh: () => void | false, listenFocus = true): void {
  const doc = inject(DOCUMENT);
  const win = doc.defaultView;
  if (!win?.setInterval) return;
  let pending: number | undefined;
  const check = () => {
    win.clearTimeout(pending);
    if (!doc.hidden && refresh() === false) pending = win.setTimeout(check, 500);
  };
  const timer = win.setInterval(check, 15000);
  win.addEventListener('gym-change', check);
  doc.addEventListener('visibilitychange', check);
  if (listenFocus) win.addEventListener('focus', check);
  inject(DestroyRef).onDestroy(() => {
    win.clearInterval(timer);
    win.clearTimeout(pending);
    doc.removeEventListener('visibilitychange', check);
    win.removeEventListener('gym-change', check);
    win.removeEventListener('focus', check);
  });
}

@Injectable({
  providedIn: 'root'
})
export class GymApiService {
  private readonly api = inject(ApiService);

  operations(months: number) {
    return this.api.get<GymOperations>('/statistics/operations', { months }).pipe(map(r => r.data));
  }

  workHours(id: number, change?: WorkWindow | number) {
    const path = '/pt/trainers/' + id + '/hours';
    const result = typeof change === 'number' ? this.api.delete<WorkWindow[]>(path + '/' + change)
      : change ? this.api.post<WorkWindow[]>(path, change) : this.api.get<WorkWindow[]>(path);
    return result.pipe(map(r => r.data));
  }

  inbox() {
    return this.api.get<InboxNotice[]>('/activity/inbox').pipe(map(r => r.data));
  }

  markRead(id: number) {
    return this.api.post<boolean>('/activity/read/' + id);
  }

  audit(before?: number) {
    return this.api.get<AuditEntry[]>('/activity/history', { before }).pipe(map(r => r.data));
  }

  // ===== USERS (ADMIN) =====
  getUsers(params?: { keyword?: string; role?: UserRole; status?: AccountStatus; page?: number; size?: number }): Observable<PageResponse<UserDto>> {
    return this.api.get<PageResponse<UserDto>>('/users', params).pipe(map(r => r.data));
  }
  createUser(body: { fullName: string; email: string; phone?: string; password: string; role: UserRole }): Observable<UserDto> {
    return this.api.post<UserDto>('/users', body).pipe(map(r => r.data));
  }
  updateUser(id: number, body: { fullName: string; phone?: string | null; avatarUrl?: string | null; role?: UserRole }): Observable<UserDto> {
    return this.api.put<UserDto>(`/users/${id}`, body).pipe(map(r => r.data));
  }
  updateUserStatus(id: number, status: AccountStatus): Observable<UserDto> {
    return this.api.patch<UserDto>(`/users/${id}/status`, { status }).pipe(map(r => r.data));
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
  getMyMemberProfile(): Observable<MemberDto> {
    return this.api.get<MemberDto>('/members/me').pipe(map(r => r.data));
  }
  updateMyMemberProfile(body: MemberProfileUpdate): Observable<MemberDto> {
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
  updateMember(id: number, body: MemberProfileUpdate): Observable<MemberDto> {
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
  getPublicPackages(): Observable<PublicPackage[]> {
    return collectPages(page => this.api.get<PageResponse<PublicPackage>>('/public/packages', { page }).pipe(map(r => r.data)));
  }

  getPackages(params?: { keyword?: string; status?: PackageStatus; category?: PackageCategory; page?: number; size?: number }): Observable<PageResponse<PackageDto>> {
    return this.api.get<PageResponse<PackageDto>>('/packages', params).pipe(map(r => r.data));
  }
  getPackageById(id: number): Observable<PackageDto> {
    return this.api.get<PackageDto>(`/packages/${id}`).pipe(map(r => r.data));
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
  getMemberships(params?: { packageId?: number; cancellationRequested?: boolean; keyword?: string; memberId?: number; status?: MembershipStatus; page?: number; size?: number }): Observable<PageResponse<MembershipDto>> {
    return this.api.get<PageResponse<MembershipDto>>('/memberships', params).pipe(map(r => r.data));
  }
  getMyMemberships(params?: { status?: MembershipStatus; page?: number; size?: number }): Observable<PageResponse<MembershipDto>> {
    return this.api.get<PageResponse<MembershipDto>>('/memberships/my', params).pipe(map(r => r.data));
  }
  createMembership(body: { memberId?: number; packageId: number; notes?: string; expectedPrice?: number }): Observable<MembershipDto> {
    return this.api.post<MembershipDto>('/memberships', body).pipe(map(r => r.data));
  }
  renewMembership(id: number, body?: { packageId?: number; notes?: string; expectedPrice?: number }): Observable<MembershipDto> {
    return this.api.put<MembershipDto>(`/memberships/${id}/renew`, body ?? {}).pipe(map(r => r.data));
  }
  requestCancellation(id: number, reason: string): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>('/memberships/' + id + '/request-cancellation', { reason }).pipe(map(r => r.data));
  }
  rejectCancellation(id: number, reason: string): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>('/memberships/' + id + '/reject-cancellation', { reason }).pipe(map(r => r.data));
  }
  freezeMembership(id: number, days: number): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>('/memberships/' + id + '/freeze?days=' + days, {}).pipe(map(r => r.data));
  }
  confirmMembership(id: number): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>(`/memberships/${id}/confirm`, {}).pipe(map(r => r.data));
  }
  cancelMembership(id: number, reason?: string): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>(`/memberships/${id}/cancel`, { reason }).pipe(map(r => r.data));
  }
  closeReviewedOrder(id: number, reason: string): Observable<MembershipDto> {
    return this.api.patch<MembershipDto>(`/memberships/${id}/close-review`, { reason }).pipe(map(r => r.data));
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
    trainerLevel?: TrainerLevel;
    experienceYears?: number;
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
    trainerLevel?: TrainerLevel;
    experienceYears?: number | null;
  }): Observable<TrainerDto> {
    return this.api.put<TrainerDto>(`/trainers/${id}`, body).pipe(map(r => r.data));
  }
  updateTrainerStatus(id: number, status: TrainerStatus): Observable<TrainerDto> {
    return this.api.patch<TrainerDto>(`/trainers/${id}/status`, { status }).pipe(map(r => r.data));
  }
  deleteTrainer(id: number): Observable<void> {
    return this.api.delete<void>(`/trainers/${id}`).pipe(map(() => undefined));
  }

  getPtOverview(month: string, trainerId?: number): Observable<PtOverview> {
    return this.api.get<PtOverview>(trainerId ? `/pt/trainers/${trainerId}` : '/pt/my', { month }).pipe(map(r => r.data));
  }
  setPtSettings(id: number, body: PtSettings) {
    return this.api.put<void>(`/pt/trainers/${id}`, body);
  }
  setPtPackages(id: number, allPackages: boolean, packageIds: number[]) {
    return this.api.put<void>('/pt/trainers/' + id + '/packages', { allPackages, packageIds });
  }
  ptAttendance(id: number, action: 'report' | 'verify', status: 'COMPLETED' | 'NO_SHOW', reason?: string) {
    return this.api.post<void>(`/pt/bookings/${id}/${action}`, { status, reason });
  }
  confirmPt(id: number) {
    return this.api.post<void>(`/pt/bookings/${id}/confirm`);
  }
  trainerAbsent(id: number, reason: string) {
    return this.api.post<void>('/pt/bookings/' + id + '/trainer-absent', { reason });
  }

  // ===== SCHEDULES =====
  getSchedules(params?: {
    keyword?: string;
    roomId?: number;
    trainerId?: number;
    status?: ScheduleStatus;
    personalTraining?: boolean;
    tier?: string;
    packageId?: number;
    availableOnly?: boolean;
    fromTime?: string;
    toTime?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDir?: string;
  }): Observable<PageResponse<ScheduleDto>> {
    return this.api.get<PageResponse<ScheduleDto>>('/schedules', params).pipe(map(r => r.data));
  }
  createSchedule(body: ScheduleInput): Observable<ScheduleDto> {
    return this.api.post<ScheduleDto>('/schedules', body).pipe(map(r => r.data));
  }
  createWeeklySchedules(schedule: ScheduleInput, daysOfWeek: string[], repeatUntil: string): Observable<ScheduleDto[]> {
    return this.api.post<ScheduleDto[]>('/schedules/weekly', { schedule, daysOfWeek, repeatUntil }).pipe(map(r => r.data));
  }
  updateSchedule(id: number, body: ScheduleInput, scope = "ONE"): Observable<ScheduleDto> {
    return this.api.put<ScheduleDto>(`/schedules/${id}?scope=${scope}`, body).pipe(map(r => r.data));
  }
  cancelSchedule(id: number): Observable<ScheduleDto> {
    return this.api.delete<ScheduleDto>(`/schedules/${id}`).pipe(map(r => r.data));
  }

  // ===== BOOKINGS =====
  getBookings(params?: { awaitingAttendance?: boolean; keyword?: string; memberId?: number; scheduleId?: number; status?: BookingStatus; page?: number; size?: number }): Observable<PageResponse<BookingDto>> {
    return this.api.get<PageResponse<BookingDto>>('/bookings', params).pipe(map(r => r.data));
  }
  getMyBookings(params?: { status?: BookingStatus; page?: number; size?: number }): Observable<PageResponse<BookingDto>> {
    return this.api.get<PageResponse<BookingDto>>('/bookings/my', params).pipe(map(r => r.data));
  }
  myWaitlist(): Observable<number[]> {
    return this.api.get<number[]>('/bookings/waitlist').pipe(map(r => r.data));
  }

  joinWaitlist(scheduleId: number, membershipId: number) {
    return this.api.post<void>('/bookings/waitlist', { scheduleId, membershipId });
  }

  leaveWaitlist(scheduleId: number) {
    return this.api.delete<void>('/bookings/waitlist/' + scheduleId);
  }

  createBooking(body: { memberId?: number; membershipId?: number; scheduleId: number; notes?: string }): Observable<BookingDto> {
    return this.api.post<BookingDto>('/bookings', body).pipe(map(r => r.data));
  }
  cancelBooking(id: number, reason?: string): Observable<BookingDto> {
    return this.api.patch<BookingDto>(`/bookings/${id}/cancel`, { reason }).pipe(map(r => r.data));
  }
  updateBookingStatus(id: number, status: BookingStatus): Observable<BookingDto> {
    return this.api.patch<BookingDto>(`/bookings/${id}/status`, { status }).pipe(map(r => r.data));
  }

  // ===== PAYMENTS =====
  getSepayStatus(): Observable<SepayStatus | null> {
    return this.api.get<SepayStatus>('/payments/sepay').pipe(
      map(response => response.data),
      catchError(() => of(null))
    );
  }
  createQrPayment(body: { membershipId: number; notes?: string }): Observable<PaymentDto> {
    return this.api.post<PaymentDto>('/payments/create-qr', body).pipe(map(r => r.data));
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
  reconcilePayment(id: number): Observable<PaymentDto> {
    return this.api.post<PaymentDto>(`/payments/${id}/reconcile`, {}).pipe(map(r => r.data));
  }

  // ===== CHECK-IN =====
  getMyQr(): Observable<MyQrDto> {
    return this.api.get<MyQrDto>('/checkin/my-qr').pipe(map(r => r.data));
  }
  rotateMyQr(): Observable<MyQrDto> {
    return this.api.post<MyQrDto>('/checkin/my-qr/rotate', {}).pipe(map(r => r.data));
  }
  previewManualCheckIn(code: string): Observable<CheckInMember> {
    return this.api.get<CheckInMember>('/checkin/manual-preview', { code }).pipe(map(r => r.data));
  }
  scanCheckIn(body: { code: string; method?: CheckInMethod; bookingId?: number; verifiedMemberId?: number }): Observable<CheckInDto> {
    return this.api.post<CheckInDto>('/checkin/scan', body).pipe(map(r => r.data));
  }
  workoutSessions(id: number): Observable<WorkoutSession[]> {
    return this.api.get<WorkoutSession[]>(`/checkin/${id}/sessions`).pipe(map(r => r.data));
  }
  confirmWorkout(id: number, bookingIds: number[]): Observable<CheckInDto> {
    return this.api.patch<CheckInDto>(`/checkin/${id}/finish`, bookingIds).pipe(map(r => r.data));
  }
  checkOut(id: number, missedExitTime?: string, exitOnly = false): Observable<CheckInDto> {
    return this.api.patch<CheckInDto>(`/checkin/${id}/checkout`, { missedExitTime, exitOnly }).pipe(map(r => r.data));
  }
  getCheckInHistory(params?: { keyword?: string; memberId?: number; status?: CheckInStatus; successfulOnly?: boolean; page?: number; size?: number }): Observable<PageResponse<CheckInDto>> {
    return this.api.get<PageResponse<CheckInDto>>('/checkin/history', params).pipe(map(r => r.data));
  }

  // ===== AI COACH =====
  chatAiCoach(message: string): Observable<AiCoachChatResponseDto> {
    return this.api.post<AiCoachChatResponseDto>('/ai-coach/chat', { message }).pipe(map(r => r.data));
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
