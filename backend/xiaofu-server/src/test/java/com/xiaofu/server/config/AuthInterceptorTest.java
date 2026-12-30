package com.xiaofu.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.server.mapper.Repository;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.mock.web.*;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthInterceptorTest {
    HandlerInterceptor interceptor(JwtService jwt,Repository repo){
        var registry=mock(InterceptorRegistry.class);var registration=new InterceptorRegistration(mock(HandlerInterceptor.class));
        when(registry.addInterceptor(any())).thenReturn(registration);
        new WebConfig(jwt,new ObjectMapper(),repo,new AppProperties()).addInterceptors(registry);
        var captured=ArgumentCaptor.forClass(HandlerInterceptor.class);verify(registry).addInterceptor(captured.capture());return captured.getValue();
    }
    @Test void missingTokenIsDeniedBeforeDatabaseAccess()throws Exception{
        var repo=mock(Repository.class);var response=new MockHttpServletResponse();
        assertFalse(interceptor(mock(JwtService.class),repo).preHandle(new MockHttpServletRequest("GET","/api/user/cart"),response,new Object()));
        assertEquals(401,response.getStatus());verifyNoInteractions(repo);
    }
    @Test void databaseOverloadDoesNotInvalidateAValidSession()throws Exception{
        var jwt=mock(JwtService.class);var repo=mock(Repository.class);
        when(jwt.parse("valid")).thenReturn(Jwts.claims(Map.of("sub","user-test","role","USER")));
        when(repo.get(any(),eq("user-test"))).thenThrow(new CannotGetJdbcConnectionException("test pool overload"));
        var request=new MockHttpServletRequest("GET","/api/user/cart");request.addHeader("Authorization","Bearer valid");var response=new MockHttpServletResponse();
        assertThrows(CannotGetJdbcConnectionException.class,()->interceptor(jwt,repo).preHandle(request,response,new Object()));
        assertNotEquals(401,response.getStatus());
    }
}
