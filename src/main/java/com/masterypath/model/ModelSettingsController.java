package com.masterypath.model;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/model-settings")
@RequiredArgsConstructor
class ModelSettingsController {

    private final ModelSettings settings;

    @GetMapping
    ModelSettings.SettingsView view() {
        return settings.view();
    }

    @PostMapping(value = "/providers", consumes = MediaType.APPLICATION_JSON_VALUE)
    ModelSettings.ProviderView saveProvider(@Valid @RequestBody ModelSettings.ProviderInput input) {
        return settings.saveProvider(input);
    }

    @PostMapping(value = "/discover", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<String> discover(@Valid @RequestBody ModelSettings.ConnectionInput input) {
        return settings.discover(input);
    }

    @PostMapping(value = "/test", consumes = MediaType.APPLICATION_JSON_VALUE)
    ModelSettings.TestResult test(@Valid @RequestBody ModelSettings.ModelInput input) {
        return settings.test(input);
    }

    @PostMapping(value = "/apply", consumes = MediaType.APPLICATION_JSON_VALUE)
    ModelSettings.ModelView apply(@Valid @RequestBody ModelSettings.ModelInput input) {
        return settings.apply(input);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> problem(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", exception.getReason()));
    }
}
