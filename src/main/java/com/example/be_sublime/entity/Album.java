package com.example.be_sublime.entity;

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
import java.sql.Date;
import java.sql.Timestamp;

@Entity
@Table(name = "tbl_album")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Album implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    private String name;

    private String avatar;

    @ManyToOne(fetch = FetchType.LAZY)
    private User user;

    private Integer totalTrack;

    private Integer duration;

    private String recordLabel;

    private String copyRight;

    private String description;

    private Boolean explicit;

    private Date releaseDate;

    private String language;

    private Byte status;

    private String createdBy;

    private Timestamp createdDate;

    private String updatedBy;

    private Timestamp updatedDate;

}
