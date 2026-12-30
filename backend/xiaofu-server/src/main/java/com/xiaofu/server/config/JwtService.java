package com.xiaofu.server.config;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;
import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Instant;
import java.util.Date;
@Component
public class JwtService {
    private final AppProperties props;
    private Key key;
    public JwtService(AppProperties props){this.props=props;}
    @PostConstruct public void initialize(){
        if(props.getJwtSecret()==null||props.getJwtSecret().getBytes(StandardCharsets.UTF_8).length<32)throw new IllegalStateException("Set xiaofu.jwt-secret / XA_JWT_SECRET to at least 32 bytes");
        key=Keys.hmacShaKeyFor(props.getJwtSecret().getBytes(StandardCharsets.UTF_8));
    }
    public String issue(String id,String role){return Jwts.builder().setSubject(id).setIssuer("xiaofu-mall").claim("role",role).setIssuedAt(new Date()).setExpiration(Date.from(Instant.now().plusSeconds(86400))).signWith(key,SignatureAlgorithm.HS256).compact();}
    public Claims parse(String token){return Jwts.parserBuilder().setSigningKey(key).requireIssuer("xiaofu-mall").build().parseClaimsJws(token).getBody();}
}
