package com.warmconnect.controller;

import com.warmconnect.dto.AdminStatisticsResponse;
import com.warmconnect.dto.BeneficiaryStatisticsResponse;
import com.warmconnect.dto.DonorStatisticsResponse;
import com.warmconnect.dto.VolunteerStatisticsResponse;
import com.warmconnect.service.StatisticsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatisticsController {

    private final StatisticsService statisticsService;

    public StatisticsController(StatisticsService statisticsService) {
        this.statisticsService = statisticsService;
    }

    @GetMapping("/api/admin/statistics")
    public ResponseEntity<AdminStatisticsResponse> adminStatistics() {
        return ResponseEntity.ok(statisticsService.getAdminStatistics());
    }

    @GetMapping("/api/donors/me/statistics")
    public ResponseEntity<DonorStatisticsResponse> donorStatistics(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(statisticsService.getDonorStatistics(jwt.getSubject()));
    }

    @GetMapping("/api/volunteers/me/statistics")
    public ResponseEntity<VolunteerStatisticsResponse> volunteerStatistics(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(statisticsService.getVolunteerStatistics(jwt.getSubject()));
    }

    @GetMapping("/api/beneficiary/me/statistics")
    public ResponseEntity<BeneficiaryStatisticsResponse> beneficiaryStatistics(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(statisticsService.getBeneficiaryStatistics(jwt.getSubject()));
    }
}
