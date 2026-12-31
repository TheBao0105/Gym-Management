import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpEventType } from '@angular/common/http';
import { Observable, filter, auditTime, retry, repeat, map, distinctUntilChanged } from 'rxjs';
import { environment } from '../../../../environments/environment';

export interface ApiResponse<T> {
  success: boolean;
  message: string;
  data: T;
  timestamp: string;
}

@Injectable({
  providedIn: 'root'
})
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiUrl;

  get<T>(path: string, params?: Record<string, string | number | boolean | undefined>): Observable<ApiResponse<T>> {
    return this.http.get<ApiResponse<T>>(this.buildUrl(path), { params: this.toParams(params) });
  }

  post<T>(path: string, body: unknown = {}): Observable<ApiResponse<T>> {
    return this.http.post<ApiResponse<T>>(this.buildUrl(path), body);
  }

  put<T>(path: string, body: unknown = {}): Observable<ApiResponse<T>> {
    return this.http.put<ApiResponse<T>>(this.buildUrl(path), body);
  }

  patch<T>(path: string, body: unknown = {}): Observable<ApiResponse<T>> {
    return this.http.patch<ApiResponse<T>>(this.buildUrl(path), body);
  }

  delete<T>(path: string): Observable<ApiResponse<T>> {
    return this.http.delete<ApiResponse<T>>(this.buildUrl(path));
  }

  changes() {
    // Keep the authenticated HttpClient stream. A ready event also catches writes missed offline.
    return this.http.get(this.buildUrl('/activity/events'), {
      responseType: 'text', observe: 'events', reportProgress: true, headers: { Accept: 'text/event-stream' }
    }).pipe(
      map(event => event.type === HttpEventType.DownloadProgress ? event.partialText ?? '' : ''),
      map(text => Math.max(text.lastIndexOf('data:ready'), text.lastIndexOf('data:refresh'))),
      filter(position => position >= 0),
      distinctUntilChanged(),
      repeat({ delay: 500 }),
      retry({ delay: 2000 }),
      auditTime(120)
    );
  }

  private buildUrl(path: string): string {
    const normalized = path.startsWith('/') ? path : `/${path}`;
    return `${this.baseUrl}${normalized}`;
  }

  private toParams(params?: Record<string, string | number | boolean | undefined>): HttpParams | undefined {
    if (!params) {
      return undefined;
    }
    let httpParams = new HttpParams();
    for (const [key, value] of Object.entries(params)) {
      if (value !== undefined && value !== null) {
        httpParams = httpParams.set(key, String(value));
      }
    }
    return httpParams;
  }
}
