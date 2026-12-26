package com.example.be_sublime.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.sql.Timestamp;

@Entity
@Table(name = "tbl_user_fcm_token")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserFcmToken implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    private User user;

    @Column(length = 512, nullable = false, unique = true)
    private String token;

    private String deviceInfo;

    private Timestamp createdDate;

    private Timestamp updatedDate;

}
