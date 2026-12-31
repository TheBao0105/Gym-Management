package com.gymmanagement.controller.training;

import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.service.training.ActivityService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/activity")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ActivityController {
    private final ActivityService service;

    @GetMapping("/inbox")
    public ApiResponse<List<ActivityService.Notice>> inbox() {
        return ApiResponse.ok(service.inbox());
    }

    @PostMapping("/read/{id}")
    public ApiResponse<Boolean> read(@PathVariable long id) {
        service.read(id);
        return ApiResponse.ok(true);
    }

    @GetMapping("/history")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<ActivityService.Audit>> audit(@RequestParam(required = false) Long before) {
        return ApiResponse.ok(service.history(before == null ? Long.MAX_VALUE : before));
    }

    @GetMapping(value="/events", produces="text/event-stream")
    public SseEmitter events(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return service.events();
    }
}
