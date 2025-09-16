package com.example.be_sublime.common;

public enum Message {

    // Account and user
    ACCOUNT_NOT_EXISTS("ERR001","Account does not exist!"),
    INVALID_PASSWORD("ERR002", "Incorrect password!"),
    EMAIL_USER_EXIST("ERR003","User name already exists!"),
    INVALID_USERNAME("ERR004", "Invalid username!"),
    INVALID_DATE_OF_BIRTH("ERR005", "Invalid date of birth!"),
    INVALID_EMAIL("ERR006", "Invalid email!"),
    UNABLE_TO_CREATE_ACCOUNT("ERR007", "Unable to create account!"),
    CANNOT_LOG_IN("ERR008", "Cannot log in!"),
    UNABLE_TO_VERIFY_INFORMATION("ERR009", "Unable to verify information!"),
    INVALID_PERMISSION("ERR010", "Invalid permission!"),
    CANNOT_ADD_NEW_USER("ERR011", "Cannot add new user!"),
    CANNOT_UPDATE_NEW_USER("ERR012", "Cannot update new user!"),
    SYSTEM_ERROR("ERR013", "System error occurred!"),
    ERROR_WHILE_GETTING_USER_LIST("ERR014", "Error while getting user list!"),
    ERROR_WHEN_GETTING_AUTHOR_DATA_TO_FILL_IN_SELECT_BOX("ERR015", "Error when getting author data to fill in select box!"),
    ERROR_WHILE_GETTING_NEW_USER_LIST("ERR016", "Error while getting new user list!"),
    ERROR_GETTING_AUTHOR_LIST("ERR017", "Error getting author list!"),
    ERROR_RETRIEVING_USER_DETAILS("ERR018", "Error retrieving user details!"),
    UNABLE_TO_UPDATE_USER_STATUS("ERR019", "Unable to update user status!"),
    INVALID_GENDER("ERR020", "Invalid gender!"),

    // Song
    CANNOT_CREATE_NEW_SONG("ERR021", "Cannot create new song!"),
    MUSIC_GENRE_DOES_NOT_EXIST("ERR022", "Music genre does not exist!"),
    AUTHOR_DOES_NOT_EXIST("ERR023", "Author does not exist!"),
    SONG_NAME_IS_BLANK("ERR024", "Song name cannot blank!"),
    PHOTO_CANNOT_BE_BLANK("ERR025", "Photo cannot be blank!"),
    AUDIO_FILE_CANNOT_BE_BLANK("ERR026", "Audio file cannot be blank!"),
    INVALID_SONG_DURATION("ERR027", "Invalid song duration!"),
    CANNOT_UPDATE_SONG("ERR028", "Cannot update song!"),
    CANNOT_UPDATE_STATUS("ERR029", "Cannot change status!"),
    SONG_DOES_NOT_EXIST("ERR030", "Song does not exist!"),
    ERROR_WHILE_RETRIEVING_SONG_LIST("ERR031", "Error while retrieving song list!"),
    ERROR_WHILE_SEARCHING_FOR_SONGS("ERR032", "Error while searching for songs!"),

    // Validation
    FIRSTNAME_CANNOT_BE_BLANK("ERR033", "Firstname cannot be blank!"),
    LASTNAME_CANNOT_BE_BLANK("ERR034", "Lastname cannot be blank!"),
    STAGE_NAME_CANNOT_BE_BLANK("ERR035", "Stage name cannot be blank!"),
    CONFIRM_PASSWORD_CANNOT_BE_BLANK("ERR036", "Confirm password cannot be blank!"),
    PASSWORDS_DO_NOT_MATCH("ERR037", "Passwords do not match!"),
    INVALID_EMAIL_FORMAT("ERR038", "Invalid email format!"),
    INVALID_PASSWORD_FORMAT("ERR039", "Invalid password format!"),
    PASSWORD_CANNOT_BE_BLANK("ERR040", "Password cannot be blank!"),
    EMAIL_CANNOT_BE_BLANK("ERR041", "Email cannot be blank!"),
    INFORMATION_CANNOT_BE_LEFT_BLANK("ERR042", "Information cannot be left blank!"),

    // Genres
    MUSIC_GENRE_NAME_CANNOT_BE_BLANK("ERR043", "Music genres name cannot be blank!"),
    LIST_IS_EMPTY("ERR044", "List is empty!"),
    ERROR_WHILE_RETRIEVING_GENRES_LIST("ERR045", "Error while retrieving genres list!"),
    GENRES_DOES_NOT_EXIST("ERR046", "Genres does not exist!"),
    INVALID_MUSIC_GENRES_NAME("ERR047", "Invalid music genres name!"),
    CANNOT_CREATE_NEW_GENRES("ERR048", "Cannot create new genres!"),
    CANNOT_UPDATE_GENRES("ERR049", "Cannot update genres!"),
    ERROR_WHILE_SEARCHING_FOR_GENRES("ERR050", "Error while searching for genres!"),

    // Album
    ERROR_WHEN_GETTING_ALBUM_DATA_FOR_SELECT_CELL("ERR051", "Error when getting album data for select cell!"),
    ERROR_WHILE_ADDING_NEW_ALBUM("ERR052", "Error while adding new album!"),
    ERROR_WHILE_UPDATING_ALBUM("ERR053", "Error while updating album!"),
    ERROR_WHILE_CHANGING_ALBUM_STATUS("ERR054", "Error while changing album status!"),
    ALBUM_DOES_NOT_EXIST("ERR055", "Album does not exist!"),
    ACCOUNT_ALREADY_EXISTS("ERR056","Account already exists!");

    private String code;

    private String message;

    Message(String code, String message) {
        this.code = code;
        this.message = message;
    }

    public String getMessage() {
        return this.message;
    }

    public String getCode() {
        return this.code;
    }

}
