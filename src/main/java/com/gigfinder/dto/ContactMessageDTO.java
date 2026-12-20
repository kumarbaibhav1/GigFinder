package com.gigfinder.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** What the Contact page sends. */
@Data
public class ContactMessageDTO {
    @NotBlank(message = "Please enter your name")
    @Size(max = 100, message = "Name is too long")
    private String name;

    @NotBlank(message = "Please enter your email")
    @Email(message = "Please enter a valid email address")
    @Size(max = 255, message = "Email is too long")
    private String email;

    /** Optional. */
    @Size(max = 200, message = "Subject is too long (at most 200 characters)")
    private String subject;

    @NotBlank(message = "Please enter a message")
    @Size(max = 5000, message = "Message is too long (at most 5000 characters)")
    private String message;

    /** Hidden in the form, so people leave it empty; spam bots tend to fill it in. */
    private String website;
}
