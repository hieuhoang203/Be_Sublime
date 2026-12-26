package com.example.be_sublime.common;

public class Constant {

    public interface RESPONSE_KEY {
        String RESULT = "RESULT_KEY";
        String DATA = "DATA_KEY";
    }

    public enum Role {
        USER,
        ARTIST,
        ADMIN
    }

    public interface StatusAlbum {
        Byte DRAFT = 0;
        Byte PUBLISHED = 1;
        Byte ARCHIVED = 2;
    }

    public interface StatusSong {
        Byte PENDING = 0;
        Byte APPROVED = 1;
        Byte REJECTED = 2;
    }

    public interface StatusUser {
        Byte PENDING = 0;
        Byte ACTIVE = 1;
        Byte INACTIVE = 2;
    }

    public interface StatusOwn {
        Byte PENDING = 0;
        Byte ACCEPTED = 1;
        Byte DECLINED = 2;
    }

    public interface ArtistRole {
        String MAIN = "MAIN";
        String FEAT = "FEAT";
    }

}
