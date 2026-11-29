package com.example.mykku.config

import jakarta.validation.constraints.NotBlank
import org.hibernate.validator.HibernateValidatorConfiguration
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class NotBlankValidationConfig {

    @Bean
    fun trimBasedNotBlankCustomizer(): ValidationConfigurationCustomizer = ValidationConfigurationCustomizer {
        val configuration = it as HibernateValidatorConfiguration
        val mapping = configuration.createConstraintMapping()
        mapping.constraintDefinition(NotBlank::class.java)
            .includeExistingValidators(false)
            .validatedBy(TrimBasedNotBlankValidator::class.java)
        configuration.addMapping(mapping)
    }
}
