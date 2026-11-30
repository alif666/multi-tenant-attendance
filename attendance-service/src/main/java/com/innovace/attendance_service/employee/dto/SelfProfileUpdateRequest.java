package com.innovace.attendance_service.employee.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashSet;
import java.util.Set;

public class SelfProfileUpdateRequest {
    @Size(max = 100) private String firstName;
    @Size(max = 100) private String lastName;
    @Size(max = 40) private String phone;
    private final Set<String> unsupportedFields = new LinkedHashSet<>();

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public Set<String> getUnsupportedFields() { return Set.copyOf(unsupportedFields); }

    @JsonAnySetter
    public void captureUnsupportedField(String name, Object ignored) {
        unsupportedFields.add(name);
    }
}
