package com.warmconnect.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatisticsServiceTest {

    private DonationRepository donationRepository;
    private BeneficiaryRequestRepository requestRepository;
    private VolunteerRepository volunteerRepository;
    private UserRepository userRepository;
    private StatisticsService service;

    @BeforeEach
    void setUp() {
        donationRepository = mock(DonationRepository.class);
        requestRepository = mock(BeneficiaryRequestRepository.class);
        volunteerRepository = mock(VolunteerRepository.class);
        userRepository = mock(UserRepository.class);
        service = new StatisticsService(
                donationRepository,
                requestRepository,
                volunteerRepository,
                userRepository);
    }

    @Test
    void adminStatisticsAggregatePersistedDonationRequestVolunteerAndPickupRecords() {
        when(donationRepository.findAll()).thenReturn(List.of(
                donation("AVAILABLE", "BLANKET", null, null),
                donation("ASSIGNED", "BLANKET", "SCHEDULED", Instant.now().plusSeconds(3600)),
                donation("DISTRIBUTED", "JACKET", "COMPLETED", Instant.now().minusSeconds(10)),
                donation("CANCELLED", "SWEATER", "CANCELLED", Instant.now().minusSeconds(20))));
        when(requestRepository.findAll(null)).thenReturn(List.of(
                request(BeneficiaryRequestStatus.PENDING),
                request(BeneficiaryRequestStatus.APPROVED),
                request(BeneficiaryRequestStatus.REJECTED),
                request(BeneficiaryRequestStatus.FULFILLED),
                request(BeneficiaryRequestStatus.CANCELLED)));
        when(userRepository.findEnabledUserIdsByRole(UserRole.VOLUNTEER))
                .thenReturn(List.of("volunteer-1", "volunteer-2"));

        var statistics = service.getAdminStatistics();

        assertEquals(4, statistics.totalDonations());
        assertEquals(1, statistics.donationsByStatus().get("AVAILABLE"));
        assertEquals(1, statistics.donationsByStatus().get("DISTRIBUTED"));
        assertEquals(5, statistics.totalBeneficiaryRequests());
        assertEquals(1, statistics.beneficiaryRequestsByStatus().get("FULFILLED"));
        assertEquals(2, statistics.totalVolunteers());
        assertEquals(3, statistics.totalPickupSchedules());
        assertEquals(1, statistics.pickupSchedulesByStatus().get("SCHEDULED"));
        assertEquals(1, statistics.pickupSchedulesByStatus().get("COMPLETED"));
        assertEquals(1, statistics.completedDistributions());
        assertEquals(2, statistics.donationsByItemType().get("BLANKET"));
        verify(requestRepository).findAll(null);
    }

    @Test
    void donorStatisticsAreCalculatedOnlyFromTheRequestedOwnerQuery() {
        when(donationRepository.findByDonorId("donor-1")).thenReturn(List.of(
                donation("AVAILABLE", "BLANKET", null, null),
                donation("CANCELLED", "JACKET", null, null)));

        var statistics = service.getDonorStatistics("donor-1");

        assertEquals(2, statistics.totalDonations());
        assertEquals(1, statistics.donationsByStatus().get("AVAILABLE"));
        assertEquals(1, statistics.donationsByStatus().get("CANCELLED"));
        verify(donationRepository).findByDonorId("donor-1");
    }

    @Test
    void volunteerStatisticsIncludeCompletedAndUpcomingPickupActivity() {
        when(volunteerRepository.findDonationsByVolunteerId("volunteer-1"))
                .thenReturn(List.of(
                        donation("ASSIGNED", "BLANKET", null, null),
                        donation("ASSIGNED", "JACKET", "SCHEDULED", Instant.now().plusSeconds(3600)),
                        donation("PICKED_UP", "SWEATER", "COMPLETED", Instant.now().minusSeconds(10)),
                        donation("DISTRIBUTED", "BLANKET", "COMPLETED", Instant.now().minusSeconds(20))));

        var statistics = service.getVolunteerStatistics("volunteer-1");

        assertEquals(4, statistics.totalDonationsHandled());
        assertEquals(3, statistics.activeAssignments());
        assertEquals(2, statistics.assignedDonations());
        assertEquals(1, statistics.pickedUpDonations());
        assertEquals(2, statistics.completedPickups());
        assertEquals(1, statistics.upcomingPickupSchedules());
        verify(volunteerRepository).findDonationsByVolunteerId("volunteer-1");
    }

    @Test
    void beneficiaryStatisticsUseOnlyRequestsForTheAuthenticatedBeneficiary() {
        when(requestRepository.findByBeneficiaryId("beneficiary-1"))
                .thenReturn(List.of(
                        request(BeneficiaryRequestStatus.PENDING),
                        request(BeneficiaryRequestStatus.FULFILLED)));

        var statistics = service.getBeneficiaryStatistics("beneficiary-1");

        assertEquals(2, statistics.totalRequests());
        assertEquals(1, statistics.requestsByStatus().get("PENDING"));
        assertEquals(1, statistics.requestsByStatus().get("FULFILLED"));
        verify(requestRepository).findByBeneficiaryId("beneficiary-1");
    }

    @Test
    void emptyRepositoriesReturnZeroTotalsAndKnownStatusBuckets() {
        when(donationRepository.findAll()).thenReturn(List.of());
        when(requestRepository.findAll(null)).thenReturn(List.of());
        when(userRepository.findEnabledUserIdsByRole(UserRole.VOLUNTEER))
                .thenReturn(List.of());
        when(donationRepository.findByDonorId("donor-1")).thenReturn(List.of());
        when(volunteerRepository.findDonationsByVolunteerId("volunteer-1"))
                .thenReturn(List.of());
        when(requestRepository.findByBeneficiaryId("beneficiary-1"))
                .thenReturn(List.of());

        var admin = service.getAdminStatistics();
        var donor = service.getDonorStatistics("donor-1");
        var volunteer = service.getVolunteerStatistics("volunteer-1");
        var beneficiary = service.getBeneficiaryStatistics("beneficiary-1");

        assertEquals(0, admin.totalDonations());
        assertEquals(0, admin.totalBeneficiaryRequests());
        assertEquals(0, admin.totalVolunteers());
        assertEquals(0, admin.totalPickupSchedules());
        assertEquals(0, donor.totalDonations());
        assertEquals(0, donor.donationsByStatus().get("AVAILABLE"));
        assertEquals(0, volunteer.activeAssignments());
        assertEquals(0, volunteer.completedPickups());
        assertEquals(0, beneficiary.totalRequests());
        assertEquals(0, beneficiary.requestsByStatus().get("PENDING"));
    }

    @Test
    void unrecognizedOrMissingValuesAreGroupedUnderUnknown() {
        Donation missing = donation(null, " ", null, null);
        Donation unrecognized = donation("LEGACY_STATE", "COAT", null, null);
        when(donationRepository.findAll()).thenReturn(List.of(missing, unrecognized));
        when(requestRepository.findAll(null)).thenReturn(List.of(request(null)));
        when(userRepository.findEnabledUserIdsByRole(UserRole.VOLUNTEER))
                .thenReturn(List.of());

        var stats = service.getAdminStatistics();

        assertEquals(2L, stats.donationsByStatus().get("UNKNOWN"));
        assertEquals(2L, stats.donationsByItemType().get("UNKNOWN"));
        assertEquals(1L, stats.beneficiaryRequestsByStatus().get("UNKNOWN"));
        assertEquals(false, stats.donationsByStatus().containsKey("LEGACY_STATE"));
        assertEquals(false, stats.donationsByItemType().containsKey("COAT"));
    }

    private static Donation donation(
            String status,
            String itemType,
            String pickupStatus,
            Instant scheduledAt) {
        Donation donation = new Donation();
        donation.setDonationId("donation-" + status + itemType);
        donation.setDonorId("donor-1");
        donation.setVolunteerId("volunteer-1");
        donation.setItemType(itemType);
        donation.setStatus(status);
        if (pickupStatus != null) {
            donation.setPickupScheduleStatus(PickupScheduleStatus.valueOf(pickupStatus));
        }
        donation.setPickupScheduledAt(scheduledAt);
        return donation;
    }

    private static BeneficiaryRequest request(BeneficiaryRequestStatus status) {
        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId("request-" + status);
        request.setBeneficiaryId("beneficiary-1");
        request.setStatus(status);
        return request;
    }
}
