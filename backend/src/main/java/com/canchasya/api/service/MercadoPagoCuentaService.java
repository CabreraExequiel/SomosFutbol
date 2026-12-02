package com.canchasya.api.service;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import com.canchasya.api.security.TokenCrypto;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import jakarta.annotation.PostConstruct;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class MercadoPagoCuentaService {
 private final MercadoPagoCuentaRepository cuentas;
 private final OAuthEstadoRepository estados;
 private final TokenCrypto crypto;
 private final WebClient webClient;
 private final Clock clock;
 @Value("${app.payments.enabled:false}") private boolean enabled;
 @Value("${app.mercadopago.oauth.enabled:false}") private boolean oauthEnabled;
 private boolean oauthDisponible(){return enabled||oauthEnabled;}
 @Value("${app.mercadopago.test-mode:true}") private boolean testMode;
 // Compatibilidad estrictamente local con respuestas sandbox sin live_mode.
 // Nunca aceptar esta compatibilidad cuando hay pagos habilitados.
 @Value("${MP_OAUTH_TEST_USER_FALLBACK:false}") private boolean testUserFallback;
 @Value("${spring.profiles.active:}") private String activeProfiles;

 @Value("${app.mercadopago.client-id:}") private String clientId;
 @Value("${app.mercadopago.client-secret:}") private String clientSecret;
 @Value("${app.backend-public-url:}") private String backend;
 @Value("${app.frontend-url:http://localhost:4200}") private String frontend;
 @PostConstruct void validar(){
  if(oauthDisponible() && (clientId.isBlank()||clientSecret.isBlank()||!backend.startsWith("https://")))
   throw new IllegalStateException("Mercado Pago requiere CLIENT_ID, CLIENT_SECRET y BACKEND_PUBLIC_URL HTTPS");
  if(testUserFallback && !fallbackPermitidoPorEntorno())
   throw new IllegalStateException("MP_OAUTH_TEST_USER_FALLBACK solo puede activarse con perfil mp-test, OAuth activo, test-mode y pagos deshabilitados");
 }
 private boolean fallbackPermitidoPorEntorno(){
  return testMode && oauthEnabled && !enabled && activeProfiles != null
   && Arrays.stream(activeProfiles.split(",")).map(String::trim).anyMatch("mp-test"::equals);
 }
 public record Estado(boolean habilitado,boolean vinculada,String cuenta,boolean pruebas){}
 public record Inicio(String url,String browser){}
 public Estado estado(User user){var c=cuentas.findById(user.getId());return new Estado(oauthDisponible(),c.isPresent(),c.map(MercadoPagoCuenta::getMpUserId).orElse(null),testMode);}
 public boolean vinculada(Long id){return cuentas.existsById(id);}
 @Transactional
 public Inicio iniciar(User user){
  if(!oauthDisponible())throw error("El cobro online todavía no está habilitado",409);
  if(user.getRole()!=Role.DUENO)throw error("Solo un dueño puede vincular una cuenta",403);
  estados.deleteByExpiresAtBefore(clock.instant());
  String state=aleatorio(),browser=aleatorio(),verifier=aleatorio();
  var e=new OAuthEstado();e.setHash(hash(state));e.setDuenoId(user.getId());e.setBrowserHash(hash(browser));e.setVerifier(crypto.cifrar(verifier));e.setExpiresAt(clock.instant().plusSeconds(600));estados.save(e);
  String url=UriComponentsBuilder.fromUriString("https://auth.mercadopago.com/authorization").queryParam("client_id",clientId).queryParam("response_type","code").queryParam("platform_id","mp").queryParam("state",state).queryParam("redirect_uri",callback()).queryParam("code_challenge",challenge(verifier)).queryParam("code_challenge_method","S256").build().encode().toUriString();
  return new Inicio(url,browser);
 }
 @Transactional
 public void completar(String state,String code,String browser){
  if(!oauthDisponible()||state==null||code==null||browser==null)throw error("La vinculación venció. Volvé a intentarlo desde tu perfil",400);
  var e=estados.bloquear(hash(state)).orElseThrow(()->error("Vinculación inválida o ya utilizada",400));
  if(!e.getExpiresAt().isAfter(clock.instant())||!MessageDigest.isEqual(e.getBrowserHash().getBytes(StandardCharsets.UTF_8),hash(browser).getBytes(StandardCharsets.UTF_8)))throw error("La vinculación venció o pertenece a otro navegador",400);
  var body=new LinkedHashMap<String,Object>();body.put("grant_type","authorization_code");body.put("code",code);body.put("redirect_uri",callback());body.put("code_verifier",crypto.descifrar(e.getVerifier()));
  var response=token(body);var anterior=cuentas.bloquear(e.getDuenoId()).orElse(null);
  var c=anterior==null?new MercadoPagoCuenta():anterior;c.setDuenoId(e.getDuenoId());
  aplicar(c,response);cuentas.save(c);estados.delete(e);
 }
 @Transactional(propagation=org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
 public String accessToken(Long duenoId){
  var c=cuentas.bloquear(duenoId).orElseThrow(()->error("El dueño debe vincular su cuenta de Mercado Pago",409));
  if(c.isLiveMode()==testMode)throw error("La cuenta de cobro no corresponde al entorno configurado",409);
  if(!c.getExpiresAt().isAfter(clock.instant().plusSeconds(120))){
   var body=new LinkedHashMap<String,Object>();body.put("grant_type","refresh_token");body.put("refresh_token",crypto.descifrar(c.getRefreshToken()));aplicar(c,token(body));cuentas.save(c);
  }
  return crypto.descifrar(c.getAccessToken());
 }
 public String collector(Long id){return cuentas.findById(id).orElseThrow(()->error("Cuenta no vinculada",409)).getMpUserId();}
 public Long duenoPorCuenta(String id){return cuentas.findByMpUserId(id).map(MercadoPagoCuenta::getDuenoId).orElse(null);}
 public URI retorno(boolean ok){return URI.create(frontend.replaceAll("/+$","")+"/perfil?mercadopago="+(ok?"vinculado":"error"));}
 private String callback(){return backend.replaceAll("/+$","")+"/api/mercadopago/callback";}
 private void aplicar(MercadoPagoCuenta c,Map<String,Object> r){
  String id=Objects.toString(r.get("user_id"),"");
  String access=Objects.toString(r.get("access_token"),"");
  String refresh=Objects.toString(r.get("refresh_token"),"");
  Object exp=r.get("expires_in");
  if(id.isBlank() || access.isBlank() || refresh.isBlank() || !(exp instanceof Number seconds)
      || seconds.longValue() <= 0){
   String categoria=id.isBlank()?"MISSING_USER_ID":access.isBlank()?"MISSING_ACCESS_TOKEN"
      :refresh.isBlank()?"MISSING_REFRESH_TOKEN":"INVALID_EXPIRES_IN";
   diagnosticoSeguro(categoria);
   throw error("Mercado Pago devolvió una respuesta OAuth incompleta",502);
  }

  boolean live;
  Object modo=r.get("live_mode");
  if(modo instanceof Boolean declarado){
   live=declarado;
   if(live==testMode){
    diagnosticoSeguro("LIVE_MODE_MISMATCH");
    throw error("La cuenta de cobro no corresponde al entorno configurado",409);
   }
  }else if(!r.containsKey("live_mode")){
   // Excepción SOLO en mp-test, con consentimiento explícito y pagos apagados.
   // 'test_user' por sí solo NO acredita que un token sea de sandbox.
   if(!testUserFallback || !fallbackPermitidoPorEntorno()){
    diagnosticoSeguro("LIVE_MODE_ABSENT");
    throw error("No se pudo verificar el entorno OAuth de Mercado Pago",502);
   }
   // La referencia OAuth distingue tokens TEST (sandbox) y APP_USR (producción).
   if(!access.startsWith("TEST-")){
    diagnosticoSeguro("LIVE_MODE_ABSENT_NOT_SANDBOX_TOKEN");
    throw error("No se pudo verificar el token sandbox del vendedor",502);
   }
   String verificacion=verificarCuentaDePrueba(access,id);
   if(verificacion!=null){
    diagnosticoSeguro(verificacion);
    throw error("No se pudo verificar la identidad del vendedor de prueba",502);
   }
   live=false;
   org.slf4j.LoggerFactory.getLogger(MercadoPagoCuentaService.class)
      .info("SF_MP_OAUTH_RESPONSE categoria=SANDBOX_TEST_USER_VERIFIED");
  }else{
   String categoria=modo==null?"LIVE_MODE_NULL"
      :modo instanceof String?"LIVE_MODE_STRING"
      :modo instanceof Number?"LIVE_MODE_NUMBER":"LIVE_MODE_UNSUPPORTED_TYPE";
   diagnosticoSeguro(categoria);
   throw error("Mercado Pago devolvió un indicador de entorno inválido",502);
  }

  if(c.getMpUserId()!=null&&!c.getMpUserId().equals(id))
   throw error("Debés volver a vincular la misma cuenta para conservar la trazabilidad de los cobros",409);
  c.setMpUserId(id);c.setAccessToken(crypto.cifrar(access));
  c.setRefreshToken(crypto.cifrar(refresh));
  c.setExpiresAt(clock.instant().plusSeconds(seconds.longValue()));
  c.setLiveMode(live);
 }

 // Consulta de identidad autorizada; no se almacena ni registra la respuesta del usuario.
 // Nunca se llama con credenciales APP_USR ni fuera del entorno mp-test controlado.
 private String verificarCuentaDePrueba(String access,String idOAuth){
  try{
   @SuppressWarnings("rawtypes")
   Map usuario=webClient.get()
      .uri("https://api.mercadolibre.com/users/me")
      .headers(headers->headers.setBearerAuth(access))
      .retrieve().bodyToMono(Map.class).block(Duration.ofSeconds(8));
   if(usuario==null)return "TEST_USER_LOOKUP_EMPTY";
   if(!idOAuth.equals(Objects.toString(usuario.get("id"),"")))
    return "TEST_USER_ID_MISMATCH";
   Object etiquetas=usuario.get("tags");
   if(!(etiquetas instanceof Collection<?> tags) || !tags.contains("test_user"))
    return "TEST_USER_TAG_NOT_CONFIRMED";
   return null;
  }catch(RuntimeException ex){
   return "TEST_USER_LOOKUP_FAILED";
  }
 }
 private void diagnosticoSeguro(String categoria){
  // Categorías prefijadas, sin URLs, cabeceras, datos personales, tokens ni excepciones.
  org.slf4j.LoggerFactory.getLogger(MercadoPagoCuentaService.class)
     .warn("SF_MP_OAUTH_RESPONSE categoria={}",categoria);
 }
 @SuppressWarnings("unchecked")
 private Map<String,Object> token(Map<String,Object> body){
  body.put("client_id",clientId);body.put("client_secret",clientSecret);
  body.put("test_token",testMode);
  try{var response=webClient.post().uri("https://api.mercadopago.com/oauth/token").bodyValue(body).retrieve().bodyToMono(Map.class).block(Duration.ofSeconds(12));if(response==null)throw error("No hubo respuesta de Mercado Pago",502);return response;}
  catch(RuntimeException e){throw error("No se pudo vincular o renovar Mercado Pago. Volvé a autorizar desde tu perfil",502);}
 }
 private static String aleatorio(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 private static byte[] digest(String value){try{return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private static String hash(String value){return HexFormat.of().formatHex(digest(value));}
 private static String challenge(String value){return Base64.getUrlEncoder().withoutPadding().encodeToString(digest(value));}
 private static ApiException error(String m,int s){return new ApiException(m,HttpStatus.valueOf(s));}
}
