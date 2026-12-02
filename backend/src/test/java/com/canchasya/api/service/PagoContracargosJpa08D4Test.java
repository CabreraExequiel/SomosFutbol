package com.canchasya.api.service;

import com.canchasya.api.controller.PagoController;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 08D4: JPA REAL + MySQL XAMPP LOCAL con transacciones rollback-only.
 * Ejecutar SOLO con -Dsf08d4.mysql=true, desde PROBAR_MERCADOPAGO_08D4_LOCAL.ps1.
 * No inicia Spring Boot web, no realiza llamadas salientes ni utiliza tokens reales.
 * Cada test INSERTA por JPA y REVIERTE por JpaTransactionManager; no deja pagos.
 * Nota: el servicio se instancia manualmente dentro de una transaccion controlada:
 * se prueban repositorios/entidades JPA reales, pero no el proxy @Transactional web.
 */
@EnabledIfSystemProperty(named = "sf08d4.mysql", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PagoContracargosJpa08D4Test {
    private static final String SECRETO = "sf08d4-secreto-solo-local-no-real";
    private static final BigDecimal MONTO = new BigDecimal("15000.00");
    private DriverManagerDataSource dataSource;
    private EntityManagerFactory emf;
    private LocalContainerEntityManagerFactoryBean fabricaJpa;
    private TransactionTemplate transacciones;
    private String paymentId;
    private Long reservaId;
    private Long pagoId;
    private Long duenoId;
    private String preferenciaId;
    private ReservaRepository reservas;
    private PagoRepository pagos;
    private MailService correo;
    private PagoController controlador;
    private AtomicReference<String> respuestaRemota;

    @BeforeAll
    void iniciarJpaExclusivamenteLocal() throws Exception {
        String url = System.getenv().getOrDefault("SF08D4_JDBC_URL",
                "jdbc:mysql://127.0.0.1:3306/canchasya?sslMode=DISABLED");
        assertTrue(url.matches("(?i)^jdbc:mysql://(127\\.0\\.0\\.1|localhost):[0-9]{1,5}/canchasya\\?sslMode=DISABLED$"),
                "SEGURIDAD: se exige jdbc:mysql://127.0.0.1:<puerto>/canchasya?sslMode=DISABLED");
        assertFalse(url.toLowerCase().contains("aiven"));
        dataSource = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SF08D4_DB_USER", "root"),
                System.getenv().getOrDefault("SF08D4_DB_PASSWORD", ""));
        try (Connection conexion = dataSource.getConnection();
             Statement consulta = conexion.createStatement();
             ResultSet resultado = consulta.executeQuery("SELECT DATABASE()")) {
            assertTrue(resultado.next());
            assertEquals("canchasya", resultado.getString(1));
        }
        fabricaJpa = new LocalContainerEntityManagerFactoryBean();
        fabricaJpa.setDataSource(dataSource);
        fabricaJpa.setPackagesToScan("com.canchasya.api.model");
        HibernateJpaVendorAdapter hibernate = new HibernateJpaVendorAdapter();
        hibernate.setGenerateDdl(false);
        fabricaJpa.setJpaVendorAdapter(hibernate);
        fabricaJpa.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", "none",
                "hibernate.dialect", "org.hibernate.dialect.MySQLDialect",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        fabricaJpa.afterPropertiesSet();
        emf = fabricaJpa.getObject();
        assertNotNull(emf);
        JpaTransactionManager gestor = new JpaTransactionManager(emf);
        gestor.setDataSource(dataSource);
        gestor.afterPropertiesSet();
        transacciones = new TransactionTemplate(gestor);
    }

    @AfterAll
    void terminarJpa() {
        if (fabricaJpa != null) fabricaJpa.destroy();
    }

    private void enTransaccionDePrueba(String estado, String importeRemoto,
                                       Ejercicio ejercicio) throws Exception {
        long idLocal = System.nanoTime() & Long.MAX_VALUE;
        paymentId = String.valueOf(8000000000000L + (idLocal % 99999999999L));
        transacciones.execute(situacion -> {
            // Cualquier error provoca rollback; incluso el camino exitoso se revierte.
            try {
                EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(emf);
                assertNotNull(em, "No se obtuvo EntityManager transaccional");
                JpaRepositoryFactory fabrica = new JpaRepositoryFactory(em);
                reservas = fabrica.getRepository(ReservaRepository.class);
                pagos = fabrica.getRepository(PagoRepository.class);
                CanchaRepository canchas = fabrica.getRepository(CanchaRepository.class);

                Cancha cancha = canchas.findAll(PageRequest.of(0, 1, Sort.by("id")))
                        .stream().findFirst().orElseThrow(() ->
                                new AssertionError("XAMPP necesita al menos una cancha local"));
                User jugador = em.createQuery("select u from User u order by u.id", User.class)
                        .setMaxResults(1).getResultStream().findFirst().orElseThrow(() ->
                                new AssertionError("XAMPP necesita al menos un usuario local"));
                duenoId = cancha.getDueno().getId();
                Reserva reserva = new Reserva();
                reserva.setCancha(cancha);
                reserva.setUser(jugador);
                reserva.setFecha(LocalDate.now().plusDays(90));
                reserva.setHoraInicio(LocalTime.of(2, 0));
                reserva.setHoraFin(LocalTime.of(3, 0));
                reserva.setMonto(MONTO);
                reserva.setEstado(EstadoReserva.PENDIENTE);
                reserva.setPagoRequerido(true);
                reserva.setCreatedAt(Instant.now());
                reserva.setExpiresAt(Instant.now().plusSeconds(7200));
                reserva = reservas.saveAndFlush(reserva);
                reservaId = reserva.getId();
                preferenciaId = "sf08d4-pref-" + reservaId;
                Pago pago = new Pago();
                pago.setReserva(reserva);
                pago.setMonto(MONTO);
                pago.setMpPreferenceId(preferenciaId);
                pago.setEstado(EstadoPago.PENDIENTE);
                pago = pagos.saveAndFlush(pago);
                pagoId = pago.getId();

                MercadoPagoCuentaService cuentas = mock(MercadoPagoCuentaService.class);
                correo = mock(MailService.class);
                NotificacionService notificaciones = mock(NotificacionService.class);
                when(cuentas.accessToken(duenoId)).thenReturn("TOKEN_SINTETICO_SOLO_TEST");
                when(cuentas.collector(duenoId)).thenReturn("4567");
                respuestaRemota = new AtomicReference<>(respuesta(estado, importeRemoto));
                WebClient webClient = WebClient.builder().exchangeFunction(solicitud -> {
                    String esperada = "https://api.mercadopago.com/v1/payments/" + paymentId;
                    if (!solicitud.url().toString().equals(esperada)) {
                        return Mono.error(new IllegalStateException(
                                "Bloqueada solicitud externa no simulada: " + solicitud.url()));
                    }
                    return Mono.just(ClientResponse.create(HttpStatus.OK)
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .body(respuestaRemota.get()).build());
                }).build();
                PagoService servicio = new PagoService(pagos, reservas, webClient,
                        correo, notificaciones, cuentas, Clock.systemUTC(), canchas);
                ReflectionTestUtils.setField(servicio, "webhookSecret", SECRETO);
                ReflectionTestUtils.setField(servicio, "testMode", true);
                controlador = new PagoController(servicio, cuentas);

                ejercicio.probar(em);
            } catch (Exception e) {
                throw new IllegalStateException("08D4 no pudo completar transaccion JPA", e);
            } finally {
                situacion.setRollbackOnly();
            }
            return null;
        });
        // SQL en una conexion NUEVA: los INSERT/UPDATE nunca deben sobrevivir al rollback.
        try (Connection conexion = dataSource.getConnection()) {
            assertEquals(0, contar(conexion, "reservas", reservaId));
            assertEquals(0, contar(conexion, "pagos", pagoId));
        }
    }

    private int contar(Connection conexion, String tabla, Long id) throws SQLException {
        assertTrue(tabla.equals("reservas") || tabla.equals("pagos"));
        try (PreparedStatement consulta = conexion.prepareStatement(
                "SELECT COUNT(*) FROM " + tabla + " WHERE id=?")) {
            consulta.setLong(1, id);
            try (ResultSet resultado = consulta.executeQuery()) {
                assertTrue(resultado.next());
                return resultado.getInt(1);
            }
        }
    }

    private String respuesta(String estado, String monto) {
        return """
                {"id":%s,"status":"%s","currency_id":"ARS",
                 "transaction_amount":%s,"collector_id":4567,
                 "external_reference":"%s","preference_id":"%s",
                 "live_mode":false,"payment_method_id":"visa",
                 "date_approved":"2026-10-30T12:00:00Z",
                 "metadata":{"pago_id":"%s","reserva_id":"%s"}}
                """.formatted(paymentId, estado, monto, pagoId, preferenciaId, pagoId, reservaId);
    }

    private String firma() throws Exception {
        String requestId = "sf08d4-local";
        String ts = Long.toString(System.currentTimeMillis());
        String mensaje = "id:" + paymentId + ";request-id:" + requestId + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "ts=" + ts + ",v1=" + HexFormat.of().formatHex(
                mac.doFinal(mensaje.getBytes(StandardCharsets.UTF_8)));
    }

    private void webhook() throws Exception {
        assertEquals(HttpStatus.OK, controlador.webhook(
                Map.of("data", Map.of("id", paymentId)), null, duenoId,
                "payment", paymentId, firma(), "sf08d4-local").getStatusCode());
    }

    private void comprobar(EntityManager em, EstadoReserva reservaEsperada, EstadoPago pagoEsperado) {
        em.flush();
        em.clear();
        assertEquals(reservaEsperada, reservas.findById(reservaId).orElseThrow().getEstado());
        assertEquals(pagoEsperado, pagos.findById(pagoId).orElseThrow().getEstado());
    }

    @FunctionalInterface
    private interface Ejercicio { void probar(EntityManager em) throws Exception; }

    @Test
    void contracargoDespuesDePagoAprobadoPersisteEnJpa() throws Exception {
        enTransaccionDePrueba("approved", "15000.00", em -> {
            webhook();
            comprobar(em, EstadoReserva.CONFIRMADA, EstadoPago.APROBADO);
            respuestaRemota.set(respuesta("charged_back", "15000.00"));
            webhook();
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.CONTRACARGO);
            verify(correo, times(1)).enviarTicketReserva(any(Reserva.class));
        });
    }

    @Test
    void contracargoSinAprobacionPreviaSePersisteEnJpa() throws Exception {
        enTransaccionDePrueba("charged_back", "15000.00", em -> {
            webhook();
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.CONTRACARGO);
            verify(correo, never()).enviarTicketReserva(any(Reserva.class));
        });
    }

    @Test
    void webhooksRepetidosYTardiosNoReabrenContracargo() throws Exception {
        enTransaccionDePrueba("approved", "15000.00", em -> {
            webhook();
            respuestaRemota.set(respuesta("charged_back", "15000.00"));
            webhook();
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.CONTRACARGO);
            webhook(); // Evento repetido
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.CONTRACARGO);
            respuestaRemota.set(respuesta("approved", "15000.00"));
            webhook(); // Aprobacion atrasada
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.CONTRACARGO);
            respuestaRemota.set(respuesta("refunded", "15000.00"));
            webhook(); // Reembolso posterior no debe etiquetar contracargo como devuelto
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.CONTRACARGO);
        });
    }

    @Test
    void reembolsoNormalSeMantieneSeparadoEnJpa() throws Exception {
        enTransaccionDePrueba("approved", "15000.00", em -> {
            webhook();
            comprobar(em, EstadoReserva.CONFIRMADA, EstadoPago.APROBADO);
            respuestaRemota.set(respuesta("refunded", "15000.00"));
            webhook();
            comprobar(em, EstadoReserva.CANCELADA, EstadoPago.REEMBOLSADO);
        });
    }

    @Test
    void contracargoConMontoIncorrectoNoCambiaEstados() throws Exception {
        enTransaccionDePrueba("charged_back", "15001.00", em -> {
            webhook();
            comprobar(em, EstadoReserva.PENDIENTE, EstadoPago.PENDIENTE);
        });
    }
}
