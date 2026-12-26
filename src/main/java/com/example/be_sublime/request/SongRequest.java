package com.example.be_sublime.request;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Date;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SongRequest {

    @NotBlank(message = "Song name cannot be blank")
    private String name;

    @NotBlank(message = "Audio URL cannot be blank")
    private String audio;

    private String avatar;

    private Integer duration;

    private String albumId;

    private String genreId;

    private String description;

    private String lyrics;

    private Date releaseDate;

    private List<String> collaboratorIds;

}
