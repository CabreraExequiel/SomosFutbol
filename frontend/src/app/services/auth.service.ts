import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { BehaviorSubject, Observable, tap } from 'rxjs';
import { environment } from '../../environments/environment';

export interface Usuario {
  id: number;
  name: string;
  email: string;
  telefono?: string;
  ciudad?: string;
  role: 'usuario' | 'dueno' | 'administrador';
  avatar?: string;
  nombreComplejo?: string;
  googleLinked?: boolean;
}

export interface RegistroRequest {
  name: string;
  email: string;
  password: string;
  telefono: string;
  ciudad?: string;
  role: 'usuario' | 'dueno';
  cbuCvu?: string;
  aliasMercadoPago?: string;
  aceptaTerminos: boolean;
  aceptaPrivacidad: boolean;
}

export interface CuentaCobro {
  cbuCvu: string | null;
  aliasMercadoPago: string | null;
  configurada: boolean;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private authApiUrl = `${environment.apiUrl}/auth`;
  private usersApiUrl = `${environment.apiUrl}/users`;
  private usuarioSubject = new BehaviorSubject<Usuario | null>(this.leerUsuarioGuardado());

  readonly usuario$ = this.usuarioSubject.asObservable();

  // El evento storage sincroniza el cierre de sesion entre pestanas del mismo origen.
  // No se utiliza para autenticar usuarios: el backend siempre valida el JWT.
  private readonly alCambiarAlmacenamiento = (event: StorageEvent): void => {
    if (event.storageArea !== localStorage) return;
    if (event.key !== 'token' && event.key !== 'usuario' && event.key !== null) return;
    this.usuarioSubject.next(this.leerUsuarioGuardado());
  };

  constructor(private http: HttpClient) {
    if (typeof window !== 'undefined') {
      window.addEventListener('storage', this.alCambiarAlmacenamiento);
    }
  }

  register(data: RegistroRequest): Observable<any> {
    return this.http.post(`${this.authApiUrl}/register`, data).pipe(
      tap((res: any) => this.guardarSesion(res))
    );
  }

  loginGoogle(credential: string, datos?: {
    telefono?: string;
    ciudad?: string;
    role?: 'usuario' | 'dueno';
    aceptaTerminos?: boolean;
    aceptaPrivacidad?: boolean;
  }): Observable<any> {
    return this.http.post(`${this.authApiUrl}/google`, { credential, ...datos }).pipe(
      tap((res: any) => this.guardarSesion(res))
    );
  }

  login(email: string, password: string): Observable<any> {
    return this.http.post(`${this.authApiUrl}/login`, { email, password }).pipe(
      tap((res: any) => this.guardarSesion(res))
    );
  }

  obtenerPerfil(): Observable<Usuario> {
    return this.http.get<Usuario>(`${this.usersApiUrl}/me`).pipe(
      tap((usuario) => this.guardarUsuario(usuario))
    );
  }

  vincularGoogle(credential: string, passwordActual: string): Observable<Usuario> {
    return this.http.post<Usuario>(`${this.usersApiUrl}/me/google/link`, { credential, passwordActual }).pipe(
      tap(usuario => this.guardarUsuario(usuario))
    );
  }

  actualizarPerfil(data: Pick<Usuario, 'name' | 'telefono' | 'ciudad'> & { nombreComplejo?: string }): Observable<Usuario> {
    return this.http.put<Usuario>(`${this.usersApiUrl}/me`, data).pipe(
      tap((usuario) => this.guardarUsuario(usuario))
    );
  }

  subirAvatar(archivo: File): Observable<Usuario> {
    const formData = new FormData();
    formData.append('archivo', archivo);
    return this.http.post<Usuario>(`${this.usersApiUrl}/me/avatar`, formData).pipe(
      tap((usuario) => this.guardarUsuario(usuario))
    );
  }

  obtenerCuentaCobro(): Observable<CuentaCobro> {
    return this.http.get<CuentaCobro>(`${this.usersApiUrl}/me/cuenta-cobro`);
  }

  actualizarCuentaCobro(data: Pick<CuentaCobro, 'cbuCvu' | 'aliasMercadoPago'>): Observable<CuentaCobro> {
    return this.http.put<CuentaCobro>(`${this.usersApiUrl}/me/cuenta-cobro`, data);
  }

  logout(): void {
    localStorage.removeItem('token');
    localStorage.removeItem('usuario');
    this.usuarioSubject.next(null);
  }

  guardarSesion(res: any): void {
    if (res?.token) {
      localStorage.setItem('token', res.token);
    }
    if (res?.user) {
      this.guardarUsuario(res.user);
    }
  }

  // No adjuntar tokens vencidos o mal formados en solicitudes posteriores.
  getToken(): string | null {
    const token = localStorage.getItem('token');
    if (!token || !this.tokenEstaVigente(token)) {
      if (token || localStorage.getItem('usuario')) this.logout();
      return null;
    }
    return token;
  }

  getUsuario(): Usuario | null {
    return this.getToken() ? this.usuarioSubject.value : null;
  }

  estaLogueado(): boolean {
    return this.getToken() !== null;
  }

  esDueno(): boolean {
    return this.getUsuario()?.role === 'dueno';
  }

  esAdmin(): boolean {
    return this.getUsuario()?.role === 'administrador';
  }

  private guardarUsuario(usuario: Usuario): void {
    localStorage.setItem('usuario', JSON.stringify(usuario));
    this.usuarioSubject.next(usuario);
  }

  // El navegador solo consulta el vencimiento; NO valida la firma del JWT.
  // La verificacion criptografica y la autorizacion corresponden a Spring Boot.
  private tokenEstaVigente(token: string): boolean {
    try {
      const partes = token.split('.');
      if (partes.length !== 3 || !partes[1]) return false;
      const payload = JSON.parse(atob(partes[1].replace(/-/g, '+').replace(/_/g, '/')));
      return typeof payload.exp === 'number'
        && Number.isFinite(payload.exp)
        && payload.exp * 1000 > Date.now();
    } catch {
      return false;
    }
  }

  private leerUsuarioGuardado(): Usuario | null {
    const token = localStorage.getItem('token');
    if (!token || !this.tokenEstaVigente(token)) {
      localStorage.removeItem('token');
      localStorage.removeItem('usuario');
      return null;
    }
    const raw = localStorage.getItem('usuario');
    if (!raw) return null;
    try {
      const usuario = JSON.parse(raw) as Usuario;
      if (!usuario || typeof usuario !== 'object') throw new Error('Usuario invalido');
      return usuario;
    } catch {
      localStorage.removeItem('usuario');
      return null;
    }
  }

}
