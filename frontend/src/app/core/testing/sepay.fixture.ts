import { Observable, of } from 'rxjs';
import { SepayStatus } from '../models/api.models';

// Local response for tests that render bank QR details. No payment service is contacted.
export function getSepayStatus(): Observable<SepayStatus> {
  return of({ enabled: true, mode: 'LIVE', reconciliationEnabled: true });
}
