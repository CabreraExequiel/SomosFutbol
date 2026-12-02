package com.canchasya.api.service;

import com.canchasya.api.dto.ReservaRequest;
import com.canchasya.api.dto.BloqueoRequest;
import com.canchasya.api.dto.HorarioRequest;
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

@EnabledIfSystemProperty(named="sf.12c4d3.mysql", matches="true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReservaDisponibilidadConcurrente12C4D3Test {
    private static final String HOST="jdbc:mysql://127.0.0.1:3306/";
    private static final String PARAM="?sslMode=DISABLED&connectTimeout=3000&socketTimeout=15000";
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-10-30T13:00:00Z"), ZoneId.of("America/Argentina/Buenos_Aires"));
    private static final LocalDate FECHA=LocalDate.of(2026,11,10);
    private String schema;
    private boolean created;
    private AnnotationConfigApplicationContext ctx;
    private ReservaService servicio;
    private ReservaRepository reservas;
    private Cancha cancha;
    private User a,owner;
    private CanchaService propietarioService;
    private DisponibilidadService disponibilidad;
    private Long horarioId;
    private static class FallaIntencional extends RuntimeException {}
    private static String user(){return System.getenv().getOrDefault("SF_12C4C3_MYSQL_USER","root");}
    private static String password(){return System.getenv().getOrDefault("SF_12C4C3_MYSQL_PASSWORD","");}
    private static Connection connect(String db) throws SQLException {return DriverManager.getConnection(HOST+db+PARAM,user(),password());}

    @Configuration(proxyBeanMethods=false)
    @EnableTransactionManagement(proxyTargetClass=true)
    @EnableJpaRepositories(basePackageClasses=ReservaRepository.class)
    @Import({ReservaService.class, DisponibilidadService.class, PromocionCanchaService.class, ComplejoOperacionGuard.class, CanchaService.class})
    static class Config {
        @Bean ArchivoService archivos(){return mock(ArchivoService.class);}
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
        schema="sf12c4d3_"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        try {
            try(Connection c=connect(""); Statement s=c.createStatement()){
                s.execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4"); created=true;
            }
            System.out.println("12C4D3 esquema creado: "+schema);
            try(Connection c=connect(schema); Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT DATABASE()")){
                assertTrue(r.next()); assertEquals(schema,r.getString(1));
            }
            var ds=new DriverManagerDataSource(HOST+schema+PARAM,user(),password());
            ctx=new AnnotationConfigApplicationContext();
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolated12C4D3",Map.of(
                "app.payments.enabled","false","app.mercadopago.test-mode","false","spring.profiles.active","12c4d3-isolated","app.reservas.mp-test-minutos-pago","15")));
            ctx.registerBean(DataSource.class,()->ds); ctx.register(Config.class); ctx.refresh();
            servicio=ctx.getBean(ReservaService.class); reservas=ctx.getBean(ReservaRepository.class);
            disponibilidad=ctx.getBean(DisponibilidadService.class);
            propietarioService=ctx.getBean(CanchaService.class);
            assertTrue(AopUtils.isAopProxy(propietarioService));
            assertTrue(AopUtils.isAopProxy(disponibilidad));
            assertTrue(AopUtils.isAopProxy(servicio),"ReservaService debe estar interceptado por Spring");
            try(Connection c=connect(schema); PreparedStatement s=c.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=? AND table_name IN ('users','canchas','reservas','horarios_disponibles','bloqueos_cancha') AND engine='InnoDB'")){
                s.setString(1,schema); try(ResultSet r=s.executeQuery()){assertTrue(r.next());assertEquals(5,r.getInt(1));}
            }
        } catch(Exception | AssertionError e){try{stop();}catch(Exception cleanup){e.addSuppressed(cleanup);}throw e;}
    }
    @AfterAll void stop() throws Exception {
        try {if(ctx!=null){ctx.close();ctx=null;}}
        finally {if(created){if(!schema.matches("sf12c4d3_[0-9a-f]{16}"))throw new IllegalStateException("Esquema invalido");
            try(Connection c=connect(""); Statement s=c.createStatement()){s.execute("DROP DATABASE `"+schema+"`");created=false;System.out.println("12C4D3 esquema eliminado: "+schema);}}}
    }
    private User usuario(String name, Role role){
        User u=new User();u.setName(name);u.setEmail(UUID.randomUUID()+"@example.invalid");u.setPassword("test-only");u.setRole(role);
        if(role==Role.DUENO)u.setAliasMercadoPago("alias.test");return ctx.getBean(UserRepository.class).save(u);
    }
    @BeforeEach void fixture(){
        new TransactionTemplate(ctx.getBean(JpaTransactionManager.class)).executeWithoutResult(status->{
            owner=usuario("Dueno",Role.DUENO);a=usuario("Jugador A",Role.USUARIO);
            var em=EntityManagerFactoryUtils.getTransactionalEntityManager(ctx.getBean(EntityManagerFactory.class));
            Ciudad ciudad=new Ciudad();ciudad.setNombre("Test-"+UUID.randomUUID());ciudad.setProvincia("Entre Rios");em.persist(ciudad);
            cancha=new Cancha();cancha.setDueno(owner);cancha.setCiudad(ciudad);cancha.setNombre("Cancha test");cancha.setActiva(true);cancha.setPrecioHora(new BigDecimal("27000.00"));
            cancha=ctx.getBean(CanchaRepository.class).save(cancha);
            HorarioDisponible h=new HorarioDisponible();h.setCancha(cancha);h.setDiaSemana(FECHA.getDayOfWeek().getValue()%7);h.setHoraInicio(LocalTime.of(14,0));h.setHoraFin(LocalTime.of(19,0));horarioId=ctx.getBean(HorarioDisponibleRepository.class).save(h).getId();
        });
    }
    private ReservaRequest req(String start,String end){var r=new ReservaRequest();r.setCanchaId(cancha.getId());r.setFecha(FECHA);r.setHoraInicio(LocalTime.parse(start));r.setHoraFin(LocalTime.parse(end));return r;}
    private List<Reserva> rows(){return reservas.findByCanchaIdAndFechaAndEstadoIn(cancha.getId(),FECHA,List.of(EstadoReserva.values()));}
    private void conflict(Runnable accion,String mensaje){
        var error=assertThrows(ApiException.class,accion::run);
        assertEquals(HttpStatus.CONFLICT,error.getStatus());
        assertTrue(error.getMessage().contains(mensaje),error.getMessage());
    }
    private void bloquear(){
        disponibilidad.bloquear(cancha.getId(),new BloqueoRequest(FECHA,LocalTime.of(15,0),LocalTime.of(17,0),"Bloqueo de prueba"),owner);
    }
    private void eliminarHorario(){propietarioService.eliminarHorario(cancha.getId(),horarioId,owner);}
    private void reservar(){assertNotNull(servicio.crear(req("15:00","16:00"),a).getId());}
    private List<BloqueoCancha> bloqueos(){return ctx.getBean(BloqueoCanchaRepository.class).findByCanchaIdAndFecha(cancha.getId(),FECHA);}
    private List<HorarioDisponible> horarios(){return ctx.getBean(HorarioDisponibleRepository.class).findByCanchaIdAndDiaSemana(cancha.getId(),FECHA.getDayOfWeek().getValue()%7);}
    private void agregar(String inicio,String fin){
        var h=new HorarioRequest();h.setDiaSemana(FECHA.getDayOfWeek().getValue()%7);
        h.setHoraInicio(LocalTime.parse(inicio));h.setHoraFin(LocalTime.parse(fin));
        propietarioService.agregarHorario(cancha.getId(),h,owner);
    }
    // Mantener abierta la primera transaccion DESPUES de ejecutar el servicio real.
    // ReservaService usa READ_COMMITTED; los servicios de agenda conservan el aislamiento por defecto.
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
    private void verificar(int cantidad,int cerrados,int publicados){
        var actual=rows();assertEquals(cantidad,actual.size());
        if(cantidad==1)assertEquals(EstadoReserva.PENDIENTE,actual.get(0).getEstado());
        assertEquals(cerrados,bloqueos().size());assertEquals(publicados,horarios().size());
        assertTrue(ctx.getBean(CanchaRepository.class).findById(cancha.getId()).orElseThrow().isActiva());
        if(cerrados==1){var b=bloqueos().get(0);assertEquals(LocalTime.of(15,0),b.getHoraInicio());assertEquals(LocalTime.of(17,0),b.getHoraFin());}
    }
    @Test void bloqueoPrimeroRechazaReserva() throws Exception {
        carrera(this::bloquear,()->conflict(this::reservar,"bloque"),false,false);verificar(0,1,1);
    }
    @Test void reservaPrimeroSeConservaConBloqueo() throws Exception {
        carrera(this::reservar,this::bloquear,true,false);verificar(1,1,1);
        conflict(()->servicio.crear(req("16:00","17:00"),a),"bloque");verificar(1,1,1);
    }
    @Test void eliminarHorarioPrimeroRechazaReserva() throws Exception {
        carrera(this::eliminarHorario,()->conflict(this::reservar,"no publicó"),false,false);verificar(0,0,0);
    }
    @Test void reservaPrimeroSeConservaSinHorario() throws Exception {
        carrera(this::reservar,this::eliminarHorario,true,false);verificar(1,0,0);
        conflict(()->servicio.crear(req("16:00","17:00"),a),"no publicó");verificar(1,0,0);
    }
    @Test void rollbackBloqueoPermiteReserva() throws Exception {
        carrera(this::bloquear,this::reservar,false,true);verificar(1,0,1);
    }
    @Test void altasConcurrentesSuperpuestas() throws Exception {
        // La agenda inicial termina a las 19:00: ambas altas son inicialmente validas.
        carrera(()->agregar("19:00","21:00"),()->conflict(()->agregar("20:00","22:00"),"superpone"),false,false);
        verificar(0,0,2);
        assertTrue(horarios().stream().anyMatch(h->h.getHoraInicio().equals(LocalTime.of(19,0))&&h.getHoraFin().equals(LocalTime.of(21,0))));
    }
}
