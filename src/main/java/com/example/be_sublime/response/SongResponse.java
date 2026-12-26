package com.example.be_sublime.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SongResponse {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ArtistCredit {
        private String id;
        private String name;
        private String avatar;
        private String artistRole; // MAIN or FEAT
        private Byte inviteStatus; // 0=PENDING, 1=ACCEPTED, 2=DECLINED
    }

    private String id;
    private String name;
    private String audio;
    private String avatar;
    private Integer duration;
    private String description;
    private String lyrics;
    private Date releaseDate;
    private Byte status;
    private String artistId;
    private String artistName;
    private List<ArtistCredit> artists;
    private List<ArtistCredit> pendingCollaborators;
    private Boolean isMainArtist;
    private String genreId;
    private String genreName;
    private String albumId;
    private String albumName;
    private Timestamp createdDate;

}
