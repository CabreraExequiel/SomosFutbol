import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ReservasComponent } from './reservas.component';
import { ReservaService } from '../../services/reserva.service';
import { PagoService } from '../../services/pago.service';

/**
 * Etapa 08D6: casos simulados exclusivamente en Karma/ChromeHeadless.
 * NO crea reservas, NO usa HTTP real ni Mercado Pago, NO confirma cobros.
 */
describe('Somos Futbol 08D6 - checkout frontend aislado', () => {
  let fixture: ComponentFixture<ReservasComponent>;
  let pagoMock: jasmine.SpyObj<PagoService>;
  let reservaMock: jasmine.SpyObj<ReservaService>;
  let resultadoRetorno: string | null;
  let registros: any[];

  function reservaDemo(override: Record<string, unknown> = {}): any {
    return {
      id: 8046,
      canchaNombre: 'Cancha demo 08D6',
      fecha: '2099-11-04',
      horaInicio: '15:30',
      horaFin: '16:30',
      monto: 27000,
      estado: 'PENDIENTE',
      estadoPago: null,
      pagoRequerido: true,
      expiresAt: '2099-11-04T17:00:00Z',
      ...override,
    };
  }

  function texto(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  function boton(selector: string): HTMLButtonElement | null {
    return (fixture.nativeElement as HTMLElement).querySelector(selector);
  }

  beforeEach(async () => {
    registros = [];
    resultadoRetorno = null;
    reservaMock = jasmine.createSpyObj<ReservaService>('ReservaService', [
      'misReservas', 'cancelar', 'datosTransferencia',
    ]);
    pagoMock = jasmine.createSpyObj<PagoService>('PagoService', [
      'crearPreferencia', 'obtenerPorReserva',
    ]);
    reservaMock.misReservas.and.callFake(() => of({ data: registros } as any));
    await TestBed.configureTestingModule({
      imports: [ReservasComponent],
      providers: [
        provideRouter([]),
        { provide: ReservaService, useValue: reservaMock },
        { provide: PagoService, useValue: pagoMock },
      ],
    }).compileComponents();
  });

  afterEach(() => {
    fixture?.destroy(); // Desuscribe cualquier temporizador del retorno del checkout.
  });

  function mostrar(reserva: any, retorno: string | null = null): void {
    registros = [reserva];
    resultadoRetorno = retorno;
    const route = TestBed.inject(ActivatedRoute);
    spyOn(route.snapshot.queryParamMap, 'get').and.callFake((name: string) => name === 'pago' ? resultadoRetorno : null);
    fixture = TestBed.createComponent(ReservasComponent);
    fixture.detectChanges();
  }

  it('muestra Pagar con Mercado Pago para reserva MP pendiente sin pago', () => {
    mostrar(reservaDemo());
    expect(boton('button.pago-button')?.textContent).toContain('Pagar con Mercado Pago');
    expect(boton('button.transferencia-button')).toBeNull();
    expect(pagoMock.crearPreferencia).not.toHaveBeenCalled();
  });

  it('no muestra Mercado Pago cuando la reserva es transferencia manual', () => {
    mostrar(reservaDemo({ pagoRequerido: false }));
    expect(boton('button.pago-button')).toBeNull();
    expect(boton('button.transferencia-button')?.textContent).toContain('Ver datos para transferir');
  });

  it('permite continuar pago MP pendiente, sin iniciar un pago al cargar la pantalla', () => {
    mostrar(reservaDemo({ estadoPago: 'PENDIENTE' }));
    expect(boton('button.pago-button')?.textContent).toContain('Continuar pago');
    expect(pagoMock.crearPreferencia).not.toHaveBeenCalled();
  });

  it('impide repetir el cobro si el pago fue aprobado', () => {
    mostrar(reservaDemo({ estadoPago: 'APROBADO', estado: 'CONFIRMADA' }));
    expect(boton('button.pago-button')).toBeNull();
  });

  it('impide iniciar un nuevo cobro si la reserva vencio', () => {
    mostrar(reservaDemo({ expiresAt: '2000-01-01T00:00:00Z' }));
    expect(boton('button.pago-button')).toBeNull();
  });

  it('reembolso: muestra mensaje y no vuelve a cobrar', () => {
    mostrar(reservaDemo({ estadoPago: 'REEMBOLSADO' }));
    expect(boton('button.pago-button')).toBeNull();
    expect(texto()).toContain('Reembolso informado');
  });

  it('contracargo: muestra disputa y NO vuelve a cobrar', () => {
    mostrar(reservaDemo({ estadoPago: 'CONTRACARGO' }));
    expect(boton('button.pago-button')).toBeNull();
    expect(texto()).toContain('Pago en disputa');
    expect(texto()).toContain('No significa que te hayan reembolsado');
  });

  it('el retorno aprobado es solo informativo: la reserva sigue pendiente sin webhook', () => {
    mostrar(reservaDemo(), 'aprobado');
    expect(texto()).toContain('Estamos verificando la confirmación');
    expect(fixture.componentInstance.reservas[0].estado).toBe('PENDIENTE');
    expect(pagoMock.crearPreferencia).not.toHaveBeenCalled();
  });

  it('el retorno rechazado no aprueba la reserva ni inicia pagos', () => {
    mostrar(reservaDemo(), 'rechazado');
    expect(texto()).toContain('El pago no pudo completarse');
    expect(fixture.componentInstance.reservas[0].estado).toBe('PENDIENTE');
    expect(pagoMock.crearPreferencia).not.toHaveBeenCalled();
  });
});
