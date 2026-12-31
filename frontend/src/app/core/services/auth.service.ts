import { Injectable, signal, computed, inject } from '@angular/core';
import { ParamMap, Router } from '@angular/router';
import { Observable, map, catchError, throwError, finalize } from 'rxjs';
import { AccountStatus, User, UserRole } from '../models/api.models';
import { ApiService } from './api/api.service';
import { StorageService } from './storage.service';

export interface UserSummaryDto {
  id: number;
  email: string;
  fullName: string;
  phone: string | null;
  avatarUrl: string | null;
  role: UserRole;
  status: AccountStatus;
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

type AuthTarget = { packageId: string; next?: never } | { next: 'ai-coach'; packageId?: never } | null;

export function authTarget(params: ParamMap): AuthTarget {
  const packageId = params.get('packageId');
  if (packageId && /^[1-9]\d*$/.test(packageId) && Number.isSafeInteger(Number(packageId))) {
    return { packageId };
  }
  return params.get('next') === 'ai-coach' ? { next: 'ai-coach' } : null;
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

  resetPassword(email: string, code: string, password: string) {
    return this.api.post<boolean>('/auth/reset-password', { email, code, password });
  }

  setUserPassword(id: number, newPassword: string): Observable<void> {
    return this.api.put<void>('/auth/users/' + id + '/password', { newPassword }).pipe(map(() => undefined));
  }

  issueResetCode(id: number) {
    return this.api.post<string>('/auth/reset-code/' + id);
  }

  getAccessToken(): string | null {
    return this.storage.getItem(this.ACCESS_TOKEN_KEY);
  }

  getRefreshToken(): string | null {
    return this.storage.getItem(this.REFRESH_TOKEN_KEY);
  }

  login(email: string, password: string, target?: AuthTarget): Observable<User> {
    return this.api.post<AuthResponseDto>('/auth/login', { email: email.trim(), password }).pipe(
      map(res => this.startSession(res.data, target))
    );
  }

  register(payload: RegisterPayload, target?: AuthTarget): Observable<User> {
    return this.api.post<AuthResponseDto>('/auth/register', payload).pipe(
      map(res => this.startSession(res.data, target))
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
        const previous = this.currentUser();
        this.currentUser.set(user);
        this.storage.setJson(this.USER_KEY, user);
        if (previous && previous.id === user.id && previous.role !== user.role) this.redirectByRole(user.role);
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

  redirectByRole(role: UserRole, target?: AuthTarget): void {
    if (target?.next === 'ai-coach') {
      this.router.navigate(['/ai-coach']);
    } else if (role === 'MEMBER' && target?.packageId) {
      this.router.navigate(['/portal/payment'], { queryParams: target });
    } else if (role === 'MEMBER') {
      this.router.navigate(['/portal/dashboard']);
    } else if (role === 'TRAINER') {
      this.router.navigate(['/trainer/dashboard']);
    } else {
      this.router.navigate(['/admin/dashboard']);
    }
  }

  private startSession(auth: AuthResponseDto, target?: AuthTarget): User {
    const user = this.persistAuth(auth);
    this.redirectByRole(user.role, target);
    return user;
  }

  private persistAuth(auth: AuthResponseDto): User {
    const user = this.mapDtoToUser(auth.user);
    this.storage.setItem(this.ACCESS_TOKEN_KEY, auth.accessToken);
    this.storage.setItem(this.REFRESH_TOKEN_KEY, auth.refreshToken);
    this.storage.setJson(this.USER_KEY, user);
    this.currentUser.set(user);
    return user;
  }

  private clearSessionStorage(): void {
    this.storage.removeItem(this.ACCESS_TOKEN_KEY);
    this.storage.removeItem(this.REFRESH_TOKEN_KEY);
    this.storage.removeItem(this.USER_KEY);
  }

  private mapDtoToUser(dto: UserSummaryDto): User {
    return {
      id: String(dto.id),
      email: dto.email,
      fullName: dto.fullName,
      role: dto.role,
      phone: dto.phone ?? ''
    };
  }
}
