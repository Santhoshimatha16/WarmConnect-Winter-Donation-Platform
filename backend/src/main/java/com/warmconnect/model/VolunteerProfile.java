package com.warmconnect.model;

import java.util.ArrayList;
import java.util.List;

public class VolunteerProfile {

    private String volunteerId;
    private boolean available;
    private List<String> serviceAreas = new ArrayList<>();
    private int maxActiveAssignments;
    private int activeAssignments;

    public String getVolunteerId() {
        return volunteerId;
    }

    public void setVolunteerId(String volunteerId) {
        this.volunteerId = volunteerId;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public List<String> getServiceAreas() {
        return serviceAreas;
    }

    public void setServiceAreas(List<String> serviceAreas) {
        this.serviceAreas = new ArrayList<>(serviceAreas);
    }

    public int getMaxActiveAssignments() {
        return maxActiveAssignments;
    }

    public void setMaxActiveAssignments(int maxActiveAssignments) {
        this.maxActiveAssignments = maxActiveAssignments;
    }

    public int getActiveAssignments() {
        return activeAssignments;
    }

    public void setActiveAssignments(int activeAssignments) {
        this.activeAssignments = activeAssignments;
    }
}
