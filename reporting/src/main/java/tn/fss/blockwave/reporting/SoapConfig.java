package tn.fss.blockwave.reporting;

import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.config.annotation.EnableWs;
import org.springframework.ws.transport.http.MessageDispatcherServlet;
import org.springframework.ws.wsdl.wsdl11.SimpleWsdl11Definition;

@EnableWs
@Configuration
public class SoapConfig {

  @Bean
  ServletRegistrationBean<MessageDispatcherServlet> soapServlet(ApplicationContext context) {
    var s = new MessageDispatcherServlet();
    s.setApplicationContext(context);
    s.setTransformWsdlLocations(true);
    return new ServletRegistrationBean<>(s, "/soap/*");
  }

  @Bean(name = "reporting")
  SimpleWsdl11Definition contract() {
    return new SimpleWsdl11Definition(new ClassPathResource("reporting.wsdl"));
  }
}
