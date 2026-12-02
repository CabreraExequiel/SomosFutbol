package com.canchasya.api.controller;
import com.canchasya.api.model.User;
import com.canchasya.api.service.MercadoPagoCuentaService;
import com.canchasya.api.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.Duration;
import java.util.Map;
@RestController @RequestMapping("/api/mercadopago") @RequiredArgsConstructor
public class MercadoPagoCuentaController {
 private final MercadoPagoCuentaService service;
 @GetMapping("/estado") @PreAuthorize("hasRole('DUENO')")
 public MercadoPagoCuentaService.Estado estado(@AuthenticationPrincipal User user){return service.estado(user);}
 @PostMapping("/vincular") @PreAuthorize("hasRole('DUENO')")
 public ResponseEntity<Map<String,String>> vincular(@AuthenticationPrincipal User user){var inicio=service.iniciar(user);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookie(inicio.browser(),600).toString()).body(Map.of("url",inicio.url()));}
 @GetMapping("/callback")
 public ResponseEntity<Void> callback(@RequestParam(required=false) String state,@RequestParam(required=false) String code,@CookieValue(name="mp_oauth",required=false) String browser){
  boolean ok;try{service.completar(state,code,browser);ok=true;}catch(ApiException e){
  ok=false;
  // Diagnostico acotado: solo categoria fija; nunca registrar code, state, cookies ni tokens.
  String detalle=java.util.Objects.toString(e.getMessage(),"").toLowerCase(java.util.Locale.ROOT);
  String categoria=detalle.contains("ya utilizada") ? "STATE_NOT_FOUND_OR_REPLAYED"
      : detalle.contains("navegador") ? "STATE_EXPIRED_OR_BROWSER_MISMATCH"
      : detalle.contains("no se pudo vincular o renovar") ? "TOKEN_EXCHANGE_FAILED"
      : detalle.contains("cuenta o entorno") ? "TOKEN_RESPONSE_OR_MODE_MISMATCH"
      : detalle.contains("misma cuenta") ? "PREVIOUS_SELLER_MISMATCH"
      : detalle.contains("habilitado") ? "OAUTH_DISABLED"
      : detalle.contains("vincul") ? "MISSING_CALLBACK_DATA_OR_EXPIRED"
      : "OTHER_API_VALIDATION";
  org.slf4j.LoggerFactory.getLogger(MercadoPagoCuentaController.class)
      .warn("SF_MP_OAUTH_CALLBACK categoria={}", categoria);
 }
  return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookie("",0).toString()).location(service.retorno(ok)).build();
 }
 private ResponseCookie cookie(String value,int seconds){return ResponseCookie.from("mp_oauth",value).httpOnly(true).secure(true).sameSite("Lax").path("/api/mercadopago").maxAge(Duration.ofSeconds(seconds)).build();}
}
