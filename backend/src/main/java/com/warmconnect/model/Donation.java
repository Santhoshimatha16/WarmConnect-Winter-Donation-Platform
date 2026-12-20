
package com.warmconnect.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

public class Donation {

    private String donationId;
    private String donorId;
    private String donorName;
    private String itemType;
    private int quantity;
    private String pickupLocation;
    private String volunteerId;

    @JsonIgnore
    private String matchedRequestId;

    @JsonIgnore
    private String imageKey;

    private String status;
    private Instant createdAt;
    private Instant pickupScheduledAt;
    private PickupScheduleStatus pickupScheduleStatus;

    public Donation() {
    }

    public String getDonationId() {
        return donationId;
    }

    public void setDonationId(String donationId) {
        this.donationId = donationId;
    }

    public String getDonorName() {
        return donorName;
    }

    public String getDonorId() {
        return donorId;
    }

    public void setDonorId(String donorId) {
        this.donorId = donorId;
    }

    public void setDonorName(String donorName) {
        this.donorName = donorName;
    }

    public String getItemType() {
        return itemType;
    }

    public void setItemType(String itemType) {
        this.itemType = itemType;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public String getPickupLocation() {
        return pickupLocation;
    }

    public void setPickupLocation(String pickupLocation) {
        this.pickupLocation = pickupLocation;
    }

    public String getVolunteerId() {
        return volunteerId;
    }

    public void setVolunteerId(String volunteerId) {
        this.volunteerId = volunteerId;
    }

    public String getMatchedRequestId() {
        return matchedRequestId;
    }

    public void setMatchedRequestId(String matchedRequestId) {
        this.matchedRequestId = matchedRequestId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getPickupScheduledAt() {
        return pickupScheduledAt;
    }

    public void setPickupScheduledAt(Instant pickupScheduledAt) {
        this.pickupScheduledAt = pickupScheduledAt;
    }

    public PickupScheduleStatus getPickupScheduleStatus() {
        return pickupScheduleStatus;
    }

    public void setPickupScheduleStatus(PickupScheduleStatus pickupScheduleStatus) {
        this.pickupScheduleStatus = pickupScheduleStatus;
    }

    @JsonIgnore
    public String getImageKey() {
        return imageKey;
    }

    public void setImageKey(String imageKey) {
        this.imageKey = imageKey;
    }

    public boolean isImageAvailable() {
        return imageKey != null;
    }

    @JsonProperty("imageAvailable")
    public void setImageAvailable(boolean imageAvailable) {
        // Image availability is derived from imageKey.
    }
}
