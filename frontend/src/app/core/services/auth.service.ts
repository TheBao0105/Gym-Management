import { Injectable, signal, computed, inject } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap, map, catchError, throwError, finalize } from 'rxjs';
import { User, UserRole } from '../models/api.models';
import { ApiService } from './api.service';
import { StorageService } from './storage.service';

export interface UserSummaryDto {
  id: number;
  email: string;
  fullName: string;
  phone: string | null;
  avatarUrl: string | null;
  role: UserRole;
  status: 'ACTIVE' | 'LOCKED';
  memberId: number | null;
  createdAt: string;
}

export interface AuthResponseDto {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: UserSummaryDto;
}

export interface RegisterPayload {
  fullName: string;
  email: string;
  phone: string;
  password: string;
}

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  private readonly router = inject(Router);
  private readonly api = inject(ApiService);
  private readonly storage = inject(StorageService);

  private readonly USER_KEY = 'apex_auth_user';
  private readonly ACCESS_TOKEN_KEY = 'apex_access_token';
  private readonly REFRESH_TOKEN_KEY = 'apex_refresh_token';

  currentUser = signal<User | null>(null);

  isLoggedIn = computed(() => !!this.currentUser() && !!this.getAccessToken());
  userRole = computed<UserRole | null>(() => this.currentUser()?.role || null);
  isAdmin = computed(() => this.currentUser()?.role === 'ADMIN');
  isEmployee = computed(() => this.currentUser()?.role === 'EMPLOYEE');
  isStaff = this.isEmployee;
  isMember = computed(() => this.currentUser()?.role === 'MEMBER');

  constructor() {
    this.restoreSession();
  }

  private restoreSession(): void {
    const token = this.storage.getItem(this.ACCESS_TOKEN_KEY);
    const savedUser = this.storage.getJson<User>(this.USER_KEY);
    if (token && savedUser) {
      this.currentUser.set(savedUser);
    } else {
      this.clearSessionStorage();
    }
  }

  getAccessToken(): string | null {
    return this.storage.getItem(this.ACCESS_TOKEN_KEY);
  }

  getRefreshToken(): string | null {
    return this.storage.getItem(this.REFRESH_TOKEN_KEY);
  }

  login(email: string, password: string): Observable<User> {
    return this.api.post<AuthResponseDto>('/auth/login', { email: email.trim(), password }).pipe(
      map(res => {
        this.persistAuth(res.data);
        const user = this.currentUser()!;
        this.redirectByRole(user.role);
        return user;
      })
    );
  }

  register(payload: RegisterPayload): Observable<User> {
    return this.api.post<AuthResponseDto>('/auth/register', payload).pipe(
      map(res => {
        this.persistAuth(res.data);
        const user = this.currentUser()!;
        this.redirectByRole(user.role);
        return user;
      })
    );
  }

  refreshToken(): Observable<string> {
    const refreshToken = this.getRefreshToken();
    if (!refreshToken) {
      return throwError(() => new Error('No refresh token available'));
    }
    return this.api.post<AuthResponseDto>('/auth/refresh', { refreshToken }).pipe(
      map(res => {
        this.persistAuth(res.data);
        return res.data.accessToken;
      }),
      catchError(err => {
        this.clearSessionAndRedirect();
        return throwError(() => err);
      })
    );
  }

  fetchMe(): Observable<User> {
    return this.api.get<UserSummaryDto>('/auth/me').pipe(
      map(res => {
        const user = this.mapDtoToUser(res.data);
        this.currentUser.set(user);
        this.storage.setJson(this.USER_KEY, user);
        return user;
      })
    );
  }

  changePassword(currentPassword: string, newPassword: string): Observable<void> {
    return this.api.put<void>('/auth/change-password', { currentPassword, newPassword }).pipe(
      map(() => undefined)
    );
  }

  logout(): void {
    const refreshToken = this.getRefreshToken();
    const token = this.getAccessToken();
    if (token) {
      this.api.post<void>('/auth/logout', refreshToken ? { refreshToken } : {})
        .pipe(
          catchError(() => []),
          finalize(() => this.clearSessionAndRedirect())
        )
        .subscribe();
    } else {
      this.clearSessionAndRedirect();
    }
  }

  clearSessionAndRedirect(): void {
    this.currentUser.set(null);
    this.clearSessionStorage();
    this.router.navigate(['/login']);
  }

  redirectByRole(role: UserRole): void {
    if (role === 'MEMBER') {
      this.router.navigate(['/portal/dashboard']);
    } else {
      this.router.navigate(['/admin/dashboard']);
    }
  }

  private persistAuth(auth: AuthResponseDto): void {
    const user = this.mapDtoToUser(auth.user);
    this.storage.setItem(this.ACCESS_TOKEN_KEY, auth.accessToken);
    this.storage.setItem(this.REFRESH_TOKEN_KEY, auth.refreshToken);
    this.storage.setJson(this.USER_KEY, user);
    this.currentUser.set(user);
  }

  private clearSessionStorage(): void {
    this.storage.removeItem(this.ACCESS_TOKEN_KEY);
    this.storage.removeItem(this.REFRESH_TOKEN_KEY);
    this.storage.removeItem(this.USER_KEY);
  }

  private mapDtoToUser(dto: UserSummaryDto): User {
    const initials = dto.fullName
      .split(' ')
      .filter(Boolean)
      .map(part => part[0])
      .join('')
      .slice(0, 2)
      .toUpperCase();

    return {
      id: String(dto.id),
      username: dto.email.split('@')[0],
      email: dto.email,
      fullName: dto.fullName,
      role: dto.role,
      phone: dto.phone ?? '',
      avatar: initials || 'AG',
      avatarUrl: dto.avatarUrl ?? undefined,
      status: dto.status,
      createdAt: dto.createdAt,
      memberId: dto.memberId != null ? String(dto.memberId) : undefined
    };
  }
}
