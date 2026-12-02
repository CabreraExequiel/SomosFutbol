package com.canchasya.api.service;

import com.canchasya.api.dto.ReservaRequest;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.model.Role;
import com.canchasya.api.repository.*;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.aop.support.AopUtils;
import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.transaction.TransactionDefinition;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named="sf.12c4d4.mysql", matches="true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReservaEstadosConcurrentes12C4D4Test {
    private static final String HOST="jdbc:mysql://127.0.0.1:3306/";
    private static final String PARAM="?sslMode=DISABLED&connectTimeout=3000&socketTimeout=15000";
    private static final Instant AHORA=Instant.parse("2026-10-30T13:00:00Z");
    private static final ZoneId ZONA=ZoneId.of("America/Argentina/Buenos_Aires");
    private static final java.util.concurrent.atomic.AtomicReference<Instant> NOW=new java.util.concurrent.atomic.AtomicReference<>(AHORA);
    private static final Clock CLOCK=new Clock(){
        public ZoneId getZone(){return ZONA;}
        public Clock withZone(ZoneId zone){return Clock.fixed(instant(),zone);}
        public Instant instant(){return NOW.get();}
    };
    private static final LocalDate FECHA=LocalDate.of(2026,11,10);
    private String schema;
    private boolean created;
    private AnnotationConfigApplicationContext ctx;
    private ReservaService servicio;
    private ReservaRepository reservas;
    private Cancha cancha;
    private User a,owner;
    private ReservaVencimientoService vencimiento;
    private Long reservaId;

    private static class FallaIntencional extends RuntimeException {}
    private static String user(){return System.getenv().getOrDefault("SF_12C4C3_MYSQL_USER","root");}
    private static String password(){return System.getenv().getOrDefault("SF_12C4C3_MYSQL_PASSWORD","");}
    private static Connection connect(String db) throws SQLException {return DriverManager.getConnection(HOST+db+PARAM,user(),password());}

    @Configuration(proxyBeanMethods=false)
    @EnableTransactionManagement(proxyTargetClass=true)
    @EnableJpaRepositories(basePackageClasses=ReservaRepository.class)
    @Import({ReservaService.class, DisponibilidadService.class, PromocionCanchaService.class, ComplejoOperacionGuard.class, ReservaVencimientoService.class})
    static class Config {
        @Bean Clock clock(){return CLOCK;}
        @Bean NotificacionService notificaciones(){return mock(NotificacionService.class);}
        @Bean MercadoPagoCuentaService cuentas(){return mock(MercadoPagoCuentaService.class);}
        @Bean BitacoraService bitacora(){return mock(BitacoraService.class);}
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds){
            var f=new LocalContainerEntityManagerFactoryBean();
            f.setDataSource(ds); f.setPackagesToScan("com.canchasya.api.model");
            f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            f.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","create-only", "hibernate.dialect.storage_engine","innodb", "hibernate.jdbc.time_zone","UTC", "hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl", "hibernate.hbm2ddl.halt_on_error","true"));
            return f;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf){return new JpaTransactionManager(emf);}
    }
    @BeforeAll void start() throws Exception {
        schema="sf12c4d4_"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        try {
            try(Connection c=connect(""); Statement s=c.createStatement()){
                s.execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4"); created=true;
            }
            System.out.println("12C4D4 esquema creado: "+schema);
            try(Connection c=connect(schema); Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT DATABASE()")){
                assertTrue(r.next()); assertEquals(schema,r.getString(1));
            }
            var ds=new DriverManagerDataSource(HOST+schema+PARAM,user(),password());
            ctx=new AnnotationConfigApplicationContext();
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolated12C4D4",Map.of(
                "app.payments.enabled","false","app.mercadopago.test-mode","false","spring.profiles.active","12c4d4-isolated","app.reservas.mp-test-minutos-pago","15")));
            ctx.registerBean(DataSource.class,()->ds); ctx.register(Config.class); ctx.refresh();
            servicio=ctx.getBean(ReservaService.class); reservas=ctx.getBean(ReservaRepository.class);
            vencimiento=ctx.getBean(ReservaVencimientoService.class);
            assertTrue(AopUtils.isAopProxy(vencimiento));
            assertTrue(AopUtils.isAopProxy(servicio),"ReservaService debe estar interceptado por Spring");
            try(Connection c=connect(schema); PreparedStatement s=c.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=? AND table_name IN ('users','canchas','reservas','horarios_disponibles','bloqueos_cancha') AND engine='InnoDB'")){
                s.setString(1,schema); try(ResultSet r=s.executeQuery()){assertTrue(r.next());assertEquals(5,r.getInt(1));}
            }
        } catch(Exception | AssertionError e){try{stop();}catch(Exception cleanup){e.addSuppressed(cleanup);}throw e;}
    }
    @AfterAll void stop() throws Exception {
        try {if(ctx!=null){ctx.close();ctx=null;}}
        finally {if(created){if(!schema.matches("sf12c4d4_[0-9a-f]{16}"))throw new IllegalStateException("Esquema invalido");
            try(Connection c=connect(""); Statement s=c.createStatement()){s.execute("DROP DATABASE `"+schema+"`");created=false;System.out.println("12C4D4 esquema eliminado: "+schema);}}}
    }
    private User usuario(String name, Role role){
        User u=new User();u.setName(name);u.setEmail(UUID.randomUUID()+"@example.invalid");u.setPassword("test-only");u.setRole(role);
        if(role==Role.DUENO)u.setAliasMercadoPago("alias.test");return ctx.getBean(UserRepository.class).save(u);
    }
    @BeforeEach void fixture(){
        NOW.set(AHORA);
        new TransactionTemplate(ctx.getBean(JpaTransactionManager.class)).executeWithoutResult(status->{
            owner=usuario("Dueno",Role.DUENO);a=usuario("Jugador A",Role.USUARIO);
            var em=EntityManagerFactoryUtils.getTransactionalEntityManager(ctx.getBean(EntityManagerFactory.class));
            Ciudad ciudad=new Ciudad();ciudad.setNombre("Test-"+UUID.randomUUID());ciudad.setProvincia("Entre Rios");em.persist(ciudad);
            cancha=new Cancha();cancha.setDueno(owner);cancha.setCiudad(ciudad);cancha.setNombre("Cancha test");cancha.setActiva(true);cancha.setPrecioHora(new BigDecimal("27000.00"));
            cancha=ctx.getBean(CanchaRepository.class).save(cancha);
            HorarioDisponible h=new HorarioDisponible();h.setCancha(cancha);h.setDiaSemana(FECHA.getDayOfWeek().getValue()%7);h.setHoraInicio(LocalTime.of(14,0));h.setHoraFin(LocalTime.of(19,0));ctx.getBean(HorarioDisponibleRepository.class).save(h);
        });
        reservaId=servicio.crear(req("15:00","16:00"),a).getId();
        clearInvocations(ctx.getBean(BitacoraService.class),ctx.getBean(NotificacionService.class));
    }
    private ReservaRequest req(String start,String end){var r=new ReservaRequest();r.setCanchaId(cancha.getId());r.setFecha(FECHA);r.setHoraInicio(LocalTime.parse(start));r.setHoraFin(LocalTime.parse(end));return r;}
    private List<Reserva> rows(){return reservas.findByCanchaIdAndFechaAndEstadoIn(cancha.getId(),FECHA,List.of(EstadoReserva.values()));}
    private void conflict(Runnable accion,String mensaje){
        var error=assertThrows(ApiException.class,accion::run);
        assertEquals(HttpStatus.CONFLICT,error.getStatus());
        assertTrue(error.getMessage().contains(mensaje),error.getMessage());
    }
    private void cancelar(){assertEquals(EstadoReserva.CANCELADA,servicio.cancelar(reservaId,a).getEstado());}
    private void confirmar(){assertEquals(EstadoReserva.CONFIRMADA,servicio.confirmar(reservaId,owner).getEstado());}
    private void vencer(){vencimiento.vencer(reservaId);}
    private void avanzar(){NOW.set(AHORA.plus(Duration.ofDays(2)));}
    private void carrera(Runnable primera,Runnable segunda,boolean reservaPrimero,boolean rollback) throws Exception {
        var saved=new CountDownLatch(1);var release=new CountDownLatch(1);var attempted=new CountDownLatch(1);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            Future<?> first=pool.submit(()->{
                var tx=new TransactionTemplate(ctx.getBean(JpaTransactionManager.class));
                if(reservaPrimero)tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
                Runnable trabajo=()->tx.executeWithoutResult(status->{
                    primera.run();
                    EntityManagerFactoryUtils.getTransactionalEntityManager(ctx.getBean(EntityManagerFactory.class)).flush();
                    saved.countDown();
                    try {if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Sin liberacion de transaccion");}
                    catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
                    if(rollback)throw new FallaIntencional();
                });
                if(rollback)assertThrows(FallaIntencional.class,trabajo::run);else trabajo.run();
            });
            assertTrue(saved.await(8,TimeUnit.SECONDS),"Primera operacion no llego al punto de espera");
            Future<?> second=pool.submit(()->{attempted.countDown();segunda.run();});
            assertTrue(attempted.await(3,TimeUnit.SECONDS));
            assertThrows(TimeoutException.class,()->second.get(350,TimeUnit.MILLISECONDS),"Segunda operacion no espero");
            release.countDown();first.get(15,TimeUnit.SECONDS);second.get(15,TimeUnit.SECONDS);
        } finally {release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(20,TimeUnit.SECONDS));}
    }
    private void verificar(EstadoReserva estado,int confirmaciones,int cancelaciones){
        var actual=rows();
        assertEquals(1,actual.size());
        assertEquals(reservaId,actual.get(0).getId());
        assertEquals(estado,actual.get(0).getEstado());
        var bit=ctx.getBean(BitacoraService.class);
        verify(bit,times(confirmaciones)).evento("RESERVA_CONFIRMADA","RESERVA",reservaId,owner.getId());
        verify(bit,times(cancelaciones)).evento("RESERVA_CANCELADA","RESERVA",reservaId,a.getId());
        var not=ctx.getBean(NotificacionService.class);
        verify(not,times(confirmaciones)).crear(any(User.class),any(User.class),eq(TipoNotificacion.RESERVA),eq("Reserva confirmada"),anyString(),eq("/reservas"),eq(reservaId));
        verify(not,times(cancelaciones)).crear(any(User.class),any(User.class),eq(TipoNotificacion.RESERVA),eq("Reserva cancelada"),anyString(),eq("/mis-canchas"),eq(reservaId));
    }
    @Test void cancelacionPrimeroImpideConfirmar() throws Exception {
        carrera(this::cancelar,()->conflict(this::confirmar,"gestionada"),false,false);
        verificar(EstadoReserva.CANCELADA,0,1);
    }
    @Test void confirmacionPrimeroImpideCancelar() throws Exception {
        carrera(this::confirmar,()->conflict(this::cancelar,"confirmada"),false,false);
        verificar(EstadoReserva.CONFIRMADA,1,0);
    }
    @Test void dosConfirmaciones() throws Exception {
        carrera(this::confirmar,()->conflict(this::confirmar,"gestionada"),false,false);
        verificar(EstadoReserva.CONFIRMADA,1,0);
    }
    @Test void dosCancelaciones() throws Exception {
        carrera(this::cancelar,this::cancelar,false,false);
        verificar(EstadoReserva.CANCELADA,0,1);
    }
    @Test void vencimientoPrimeroImpideConfirmar() throws Exception {
        avanzar();
        carrera(this::vencer,()->conflict(this::confirmar,"venció"),false,false);
        verificar(EstadoReserva.CANCELADA,0,0);
    }
    @Test void confirmacionPrimeroSobreviveVencimiento() throws Exception {
        carrera(this::confirmar,()->{avanzar();vencer();},false,false);
        verificar(EstadoReserva.CONFIRMADA,1,0);
    }
    @Test void rollbackCancelacionPermiteConfirmar() throws Exception {
        carrera(this::cancelar,this::confirmar,false,true);
        // Los mocks registran invocaciones incluso si la transaccion se revierte.
        verificar(EstadoReserva.CONFIRMADA,1,1);
    }
}
