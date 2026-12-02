package com.canchasya.api.service;

import com.canchasya.api.dto.ReservaRequest;
import com.canchasya.api.dto.ReservaResponse;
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
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named="sf.12c4c4.mysql", matches="true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReservaIntegracionJpa12C4C4Test {
    private static final String HOST="jdbc:mysql://127.0.0.1:3306/";
    private static final String PARAM="?sslMode=DISABLED&connectTimeout=3000&socketTimeout=15000";
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-10-30T13:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private static final LocalDate FECHA=LocalDate.of(2026,11,10);
    private static final AtomicReference<Gate> GATE=new AtomicReference<>();
    private String schema;
    private boolean created;
    private AnnotationConfigApplicationContext ctx;
    private ReservaService servicio;
    private ReservaRepository reservas;
    private Cancha cancha;
    private User a,b;
    private record Gate(Thread first, CountDownLatch saved, CountDownLatch release, boolean rollback) {}
    private static class FallaIntencional extends RuntimeException {}
    private static String user(){return System.getenv().getOrDefault("SF_12C4C3_MYSQL_USER","root");}
    private static String password(){return System.getenv().getOrDefault("SF_12C4C3_MYSQL_PASSWORD","");}
    private static Connection connect(String db) throws SQLException {return DriverManager.getConnection(HOST+db+PARAM,user(),password());}

    @Configuration(proxyBeanMethods=false)
    @EnableTransactionManagement(proxyTargetClass=true)
    @EnableJpaRepositories(basePackageClasses=ReservaRepository.class)
    @Import({ReservaService.class, DisponibilidadService.class, PromocionCanchaService.class, ComplejoOperacionGuard.class})
    static class Config {
        @Bean Clock clock(){return CLOCK;}
        @Bean NotificacionService notificaciones(){return mock(NotificacionService.class);}
        @Bean MercadoPagoCuentaService cuentas(){return mock(MercadoPagoCuentaService.class);}
        @Bean BitacoraService bitacora(){return mock(BitacoraService.class, invocation -> {
            Gate g=GATE.get();
            if(g!=null && Thread.currentThread()==g.first() && invocation.getMethod().getName().equals("evento")){
                g.saved().countDown();
                if(!g.release().await(8,TimeUnit.SECONDS)) throw new IllegalStateException("Sin liberacion de transaccion");
                if(g.rollback()) throw new FallaIntencional();
            }
            return RETURNS_DEFAULTS.answer(invocation);
        });}
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds){
            var f=new LocalContainerEntityManagerFactoryBean();
            f.setDataSource(ds); f.setPackagesToScan("com.canchasya.api.model");
            f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            f.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", "create-only",
                "hibernate.dialect.storage_engine", "innodb",
                "hibernate.jdbc.time_zone", "UTC",
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl",
                "hibernate.hbm2ddl.halt_on_error", "true"
            ));
            return f;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf){return new JpaTransactionManager(emf);}
    }
    @BeforeAll void start() throws Exception {
        schema="sf12c4c4_"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        try {
            try(Connection c=connect(""); Statement s=c.createStatement()){
                s.execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4"); created=true;
            }
            System.out.println("12C4C4 esquema creado: "+schema);
            try(Connection c=connect(schema); Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT DATABASE()")){
                assertTrue(r.next()); assertEquals(schema,r.getString(1));
            }
            var ds=new DriverManagerDataSource(HOST+schema+PARAM,user(),password());
            ctx=new AnnotationConfigApplicationContext();
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolated12C4C4",Map.of(
                "app.payments.enabled","false","app.mercadopago.test-mode","false","spring.profiles.active","12c4c4-isolated","app.reservas.mp-test-minutos-pago","15")));
            ctx.registerBean(DataSource.class,()->ds); ctx.register(Config.class); ctx.refresh();
            servicio=ctx.getBean(ReservaService.class); reservas=ctx.getBean(ReservaRepository.class);
            assertTrue(AopUtils.isAopProxy(servicio),"ReservaService debe estar interceptado por Spring");
            try(Connection c=connect(schema); PreparedStatement s=c.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=? AND table_name IN ('users','canchas','reservas','horarios_disponibles','bloqueos_cancha') AND engine='InnoDB'")){
                s.setString(1,schema); try(ResultSet r=s.executeQuery()){assertTrue(r.next());assertEquals(5,r.getInt(1));}
            }
        } catch(Exception | AssertionError e){try{stop();}catch(Exception cleanup){e.addSuppressed(cleanup);}throw e;}
    }
    @AfterAll void stop() throws Exception {
        try {if(ctx!=null){ctx.close();ctx=null;}}
        finally {if(created){if(!schema.matches("sf12c4c4_[0-9a-f]{16}"))throw new IllegalStateException("Esquema invalido");
            try(Connection c=connect(""); Statement s=c.createStatement()){s.execute("DROP DATABASE `"+schema+"`");created=false;System.out.println("12C4C4 esquema eliminado: "+schema);}}}
    }
    private User usuario(String name, Role role){
        User u=new User();u.setName(name);u.setEmail(UUID.randomUUID()+"@example.invalid");u.setPassword("test-only");u.setRole(role);
        if(role==Role.DUENO)u.setAliasMercadoPago("alias.test");return ctx.getBean(UserRepository.class).save(u);
    }
    @BeforeEach void fixture(){
        GATE.set(null);
        new TransactionTemplate(ctx.getBean(JpaTransactionManager.class)).executeWithoutResult(status->{
            User owner=usuario("Dueno",Role.DUENO);a=usuario("Jugador A",Role.USUARIO);b=usuario("Jugador B",Role.USUARIO);
            var em=EntityManagerFactoryUtils.getTransactionalEntityManager(ctx.getBean(EntityManagerFactory.class));
            Ciudad ciudad=new Ciudad();ciudad.setNombre("Test-"+UUID.randomUUID());ciudad.setProvincia("Entre Rios");em.persist(ciudad);
            cancha=new Cancha();cancha.setDueno(owner);cancha.setCiudad(ciudad);cancha.setNombre("Cancha test");cancha.setActiva(true);cancha.setPrecioHora(new BigDecimal("27000.00"));
            cancha=ctx.getBean(CanchaRepository.class).save(cancha);
            HorarioDisponible h=new HorarioDisponible();h.setCancha(cancha);h.setDiaSemana(FECHA.getDayOfWeek().getValue()%7);h.setHoraInicio(LocalTime.of(14,0));h.setHoraFin(LocalTime.of(19,0));ctx.getBean(HorarioDisponibleRepository.class).save(h);
        });
    }
    private ReservaRequest req(String start,String end){var r=new ReservaRequest();r.setCanchaId(cancha.getId());r.setFecha(FECHA);r.setHoraInicio(LocalTime.parse(start));r.setHoraFin(LocalTime.parse(end));return r;}
    private List<Reserva> rows(){return reservas.findByCanchaIdAndFechaAndEstadoIn(cancha.getId(),FECHA,List.of(EstadoReserva.values()));}
    private void conflict(ReservaRequest r,User u){assertEquals(HttpStatus.CONFLICT,assertThrows(ApiException.class,()->servicio.crear(r,u)).getStatus());}
    private void race(String start,String end,boolean secondAllowed,boolean rollback) throws Exception {
        var saved=new CountDownLatch(1);var release=new CountDownLatch(1);var attempted=new CountDownLatch(1);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            Future<?> first=pool.submit(()->{
                GATE.set(new Gate(Thread.currentThread(),saved,release,rollback));
                if(rollback)assertThrows(FallaIntencional.class,()->servicio.crear(req("15:00","16:00"),a));
                else assertNotNull(servicio.crear(req("15:00","16:00"),a).getId());
            });
            assertTrue(saved.await(8,TimeUnit.SECONDS),"Primera reserva no llego a bitacora");
            Future<?> second=pool.submit(()->{attempted.countDown();if(secondAllowed)assertNotNull(servicio.crear(req(start,end),b).getId());else conflict(req(start,end),b);});
            assertTrue(attempted.await(3,TimeUnit.SECONDS));
            assertThrows(TimeoutException.class,()->second.get(350,TimeUnit.MILLISECONDS),"Segunda operacion no espero");
            release.countDown();first.get(15,TimeUnit.SECONDS);second.get(15,TimeUnit.SECONDS);
            assertEquals(rollback?1:secondAllowed?2:1,rows().size());
            if(rollback)assertEquals(b.getId(),rows().get(0).getUser().getId());
        } finally {release.countDown();pool.shutdownNow();try{assertTrue(pool.awaitTermination(20,TimeUnit.SECONDS));}finally{GATE.set(null);}}
    }
    @Test void mismoTurno() throws Exception {race("15:00","16:00",false,false);}
    @Test void superposicionParcial() throws Exception {race("15:30","16:30",false,false);}
    @Test void turnosContiguos() throws Exception {race("16:00","17:00",true,false);}
    @Test void rollbackLiberaTurno() throws Exception {race("15:00","16:00",true,true);}
    @Test void pendienteVencidaPermiteNuevaReserva(){
        var old=new Reserva();old.setUser(a);old.setCancha(cancha);old.setFecha(FECHA);old.setHoraInicio(LocalTime.of(15,0));old.setHoraFin(LocalTime.of(16,0));old.setMonto(new BigDecimal("27000.00"));old.setEstado(EstadoReserva.PENDIENTE);old.setCreatedAt(CLOCK.instant().minusSeconds(7200));old.setExpiresAt(CLOCK.instant().minusSeconds(60));reservas.saveAndFlush(old);
        ReservaResponse result=servicio.crear(req("15:00","16:00"),b);assertNotNull(result.getId());assertEquals(2,rows().size());assertEquals(1,rows().stream().filter(ctx.getBean(DisponibilidadService.class)::ocupa).count());
    }
    @Test void horarioBloqueado(){
        var bloqueo=new BloqueoCancha();bloqueo.setCancha(cancha);bloqueo.setFecha(FECHA);bloqueo.setHoraInicio(LocalTime.of(15,0));bloqueo.setHoraFin(LocalTime.of(16,0));bloqueo.setMotivo("Prueba");ctx.getBean(BloqueoCanchaRepository.class).saveAndFlush(bloqueo);
        conflict(req("15:00","16:00"),a);assertTrue(rows().isEmpty());
    }
}
