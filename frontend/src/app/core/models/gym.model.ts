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
