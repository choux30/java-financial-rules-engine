package dev.clausework;

import com.fasterxml.jackson.databind.cfg.*;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class Application {
  public static void main(String[] args) {
    SpringApplication.run(Application.class, args);
  }

  @Bean
  Jackson2ObjectMapperBuilderCustomizer strictStrings() {
    return b ->
        b.postConfigurer(
            mapper -> {
              for (var shape :
                  new CoercionInputShape[] {
                    CoercionInputShape.Float, CoercionInputShape.Integer, CoercionInputShape.Boolean
                  })
                mapper
                    .coercionConfigFor(LogicalType.Textual)
                    .setCoercion(shape, CoercionAction.Fail);
            });
  }

  @Bean
  ApplicationRunner load(Registry registry) {
    return args -> registry.seed();
  }
}
