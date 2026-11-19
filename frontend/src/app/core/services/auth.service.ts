import { Injectable, signal, computed, inject } from '@angular/core';
import { Router } from '@angular/router';
import { User, UserRole } from '../models/gym.model';
import { GymDataService } from './gym-data.service';

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  private readonly router = inject(Router);
  private readonly gymData = inject(GymDataService);
  private readonly AUTH_KEY = 'apex_auth_user';

  // Signals
  currentUser = signal<User | null>(null);

  // Computeds
  isLoggedIn = computed(() => !!this.currentUser());
  userRole = computed<UserRole | null>(() => this.currentUser()?.role || null);
  isAdmin = computed(() => this.currentUser()?.role === 'ADMIN');
  isStaff = computed(() => this.currentUser()?.role === 'STAFF');
  isMember = computed(() => this.currentUser()?.role === 'MEMBER');

  constructor() {
    this.restoreSession();
  }

  private restoreSession() {
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        const saved = localStorage.getItem(this.AUTH_KEY);
        if (saved) {
          const user = JSON.parse(saved);
          this.currentUser.set(user);
          return;
        }
      }
    } catch (e) {
      console.warn('Auth storage read error', e);
    }

    // Default demo login as ADMIN for easy initial exploration
    this.quickLoginAs('ADMIN');
  }

  login(email: string, password: string): { success: boolean; message: string } {
    const user = this.gymData.users().find(u => u.email.toLowerCase() === email.trim().toLowerCase());
    if (!user) {
      return { success: false, message: 'Email không tồn tại trong hệ thống!' };
    }

    if (user.status === 'BLOCKED') {
      return { success: false, message: 'Tài khoản của bạn đã bị khóa. Vui lòng liên hệ ban quản trị.' };
    }

    this.setCurrentUser(user);
    this.redirectByRole(user.role);
    return { success: true, message: `Đăng nhập thành công với vai trò ${user.role}!` };
  }

  quickLoginAs(role: UserRole) {
    const user = this.gymData.users().find(u => u.role === role);
    if (user) {
      this.setCurrentUser(user);
    }
  }

  register(data: { fullName: string; email: string; phone: string; password: string }): { success: boolean; message: string } {
    const exists = this.gymData.users().some(u => u.email.toLowerCase() === data.email.trim().toLowerCase());
    if (exists) {
      return { success: false, message: 'Email này đã được đăng ký tài khoản!' };
    }

    // Create member entity
    const initials = data.fullName.split(' ').map(n => n[0]).join('').slice(0, 2).toUpperCase();
    const newMember = this.gymData.addMember({
      fullName: data.fullName,
      email: data.email,
      phone: data.phone,
      gender: 'NAM',
      dob: '2000-01-01',
      address: 'TP. Hồ Chí Minh',
      packageId: 'PKG-01',
      packageName: 'Standard Gym Fit (3 Tháng)',
      packageType: 'BASIC',
      startDate: new Date().toISOString().split('T')[0],
      expiryDate: new Date(Date.now() + 90 * 86400000).toISOString().split('T')[0],
      remainingPtSessions: 1,
      status: 'ACTIVE',
      avatar: initials || 'MB',
      emergencyContact: 'Gia đình',
      emergencyPhone: data.phone,
      heightCm: 170,
      weightKg: 65,
      bmi: 22.5,
      bodyFatPct: 18.0,
      muscleMassKg: 30.0,
      notes: 'Đăng ký tài khoản trực tuyến mới'
    });

    // Create user account
    const newUser = this.gymData.addUser({
      username: data.email.split('@')[0],
      email: data.email,
      fullName: data.fullName,
      role: 'MEMBER',
      phone: data.phone,
      avatar: initials || 'MB',
      status: 'ACTIVE',
      memberId: newMember.id
    });

    this.setCurrentUser(newUser);
    this.router.navigate(['/portal/dashboard']);
    return { success: true, message: 'Đăng ký thành công! Chào mừng hội viên mới.' };
  }

  logout() {
    this.currentUser.set(null);
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        localStorage.removeItem(this.AUTH_KEY);
      }
    } catch (e) {
      console.warn('Logout storage error', e);
    }
    this.router.navigate(['/login']);
  }

  private setCurrentUser(user: User) {
    this.currentUser.set(user);
    try {
      if (typeof window !== 'undefined' && window.localStorage) {
        localStorage.setItem(this.AUTH_KEY, JSON.stringify(user));
      }
    } catch (e) {
      console.warn('Auth storage write error', e);
    }
  }

  redirectByRole(role: UserRole) {
    if (role === 'MEMBER') {
      this.router.navigate(['/portal/dashboard']);
    } else {
      this.router.navigate(['/admin/dashboard']);
    }
  }
}
