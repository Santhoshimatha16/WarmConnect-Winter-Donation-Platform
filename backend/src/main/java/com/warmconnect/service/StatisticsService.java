package com.warmconnect.service;

import com.warmconnect.dto.AdminStatisticsResponse;
import com.warmconnect.dto.BeneficiaryStatisticsResponse;
import com.warmconnect.dto.DonorStatisticsResponse;
import com.warmconnect.dto.VolunteerStatisticsResponse;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.UserRepository;
import com.warmconnect.repository.VolunteerRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

@Service
public class StatisticsService {

    private static final String[] ITEM_TYPES = {"BLANKET", "JACKET", "SWEATER"};

    private final DonationRepository donationRepository;
    private final BeneficiaryRequestRepository requestRepository;
    private final VolunteerRepository volunteerRepository;
    private final UserRepository userRepository;

    public StatisticsService(
            DonationRepository donationRepository,
            BeneficiaryRequestRepository requestRepository,
            VolunteerRepository volunteerRepository,
            UserRepository userRepository) {
        this.donationRepository = donationRepository;
        this.requestRepository = requestRepository;
        this.volunteerRepository = volunteerRepository;
        this.userRepository = userRepository;
    }

    public AdminStatisticsResponse getAdminStatistics() {
        List<Donation> donations = donationRepository.findAll();
        List<BeneficiaryRequest> requests = requestRepository.findAll(null);
        List<Donation> scheduledDonations = donations.stream()
                .filter(donation -> donation.getPickupScheduledAt() != null)
                .toList();

        return new AdminStatisticsResponse(
                donations.size(),
                countByStatus(donations, Donation::getStatus, enumNames(DonationStatus.values())),
                requests.size(),
                countByStatus(
                        requests,
                        request -> request.getStatus() == null
                                ? null
                                : request.getStatus().name(),
                        enumNames(BeneficiaryRequestStatus.values())),
                userRepository.findEnabledUserIdsByRole(UserRole.VOLUNTEER).size(),
                scheduledDonations.size(),
                countByStatus(
                        scheduledDonations,
                        donation -> donation.getPickupScheduleStatus() == null
                                ? null
                                : donation.getPickupScheduleStatus().name(),
                        enumNames(PickupScheduleStatus.values())),
                count(donations, donation ->
                        DonationStatus.DISTRIBUTED.name().equals(donation.getStatus())),
                countByStatus(donations, Donation::getItemType, ITEM_TYPES));
    }

    public DonorStatisticsResponse getDonorStatistics(String donorId) {
        List<Donation> donations = donationRepository.findByDonorId(donorId);
        return new DonorStatisticsResponse(
                donations.size(),
                countByStatus(donations, Donation::getStatus, enumNames(DonationStatus.values())));
    }

    public VolunteerStatisticsResponse getVolunteerStatistics(String volunteerId) {
        List<Donation> donations =
                volunteerRepository.findDonationsByVolunteerId(volunteerId);
        Instant now = Instant.now();
        return new VolunteerStatisticsResponse(
                donations.size(),
                count(donations, donation ->
                        isActiveAssignment(donation.getStatus())),
                count(donations, donation ->
                        DonationStatus.ASSIGNED.name().equals(donation.getStatus())),
                count(donations, donation ->
                        DonationStatus.PICKED_UP.name().equals(donation.getStatus())),
                count(donations, StatisticsService::isPickupCompleted),
                count(donations, donation ->
                        donation.getPickupScheduleStatus() == PickupScheduleStatus.SCHEDULED
                                && donation.getPickupScheduledAt() != null
                                && donation.getPickupScheduledAt().isAfter(now)),
                countByStatus(donations, Donation::getStatus, enumNames(DonationStatus.values())));
    }

    public BeneficiaryStatisticsResponse getBeneficiaryStatistics(String beneficiaryId) {
        List<BeneficiaryRequest> requests =
                requestRepository.findByBeneficiaryId(beneficiaryId);
        return new BeneficiaryStatisticsResponse(
                requests.size(),
                countByStatus(
                        requests,
                        request -> request.getStatus() == null
                                ? null
                                : request.getStatus().name(),
                        enumNames(BeneficiaryRequestStatus.values())));
    }

    private static boolean isActiveAssignment(String status) {
        return DonationStatus.ASSIGNED.name().equals(status)
                || DonationStatus.PICKED_UP.name().equals(status);
    }

    private static boolean isPickupCompleted(Donation donation) {
        return donation.getPickupScheduleStatus() == PickupScheduleStatus.COMPLETED
                || DonationStatus.PICKED_UP.name().equals(donation.getStatus())
                || DonationStatus.DISTRIBUTED.name().equals(donation.getStatus());
    }

    private static <T> long count(List<T> items, Predicate<T> predicate) {
        return items.stream().filter(predicate).count();
    }

    private static <T> Map<String, Long> countByStatus(
            List<T> items,
            Function<T, String> statusOf,
            String[] knownValues) {
        Map<String, Long> counts = emptyCounts(knownValues);
        for (T item : items) {
            String status = statusOf.apply(item);
            String bucket = status != null && counts.containsKey(status) ? status : "UNKNOWN";
            counts.merge(bucket, 1L, Long::sum);
        }
        return Collections.unmodifiableMap(counts);
    }

    private static Map<String, Long> emptyCounts(String[] values) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String value : values) {
            counts.put(value, 0L);
        }
        return counts;
    }

    private static String[] enumNames(Enum<?>[] values) {
        List<String> names = new ArrayList<>(values.length);
        for (Enum<?> value : values) {
            names.add(value.name());
        }
        return names.toArray(String[]::new);
    }
}
