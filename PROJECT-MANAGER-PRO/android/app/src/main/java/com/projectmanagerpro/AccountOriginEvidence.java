package com.projectmanagerpro;

import java.net.URI;

/** Diagnostic classification, never an authorization or account identity. */
public enum AccountOriginEvidence {
    UNKNOWN("не проверено"), ABSENT("строка не найдена"), AMBIGUOUS("несколько строк"),
    HIDDEN("скрыта"), FOCUSED("редактируется"), EMPTY("пустая"),
    SCHEME_UNSHOWN("домен виден, HTTPS не показан"), EXACT_HTTPS("виден точный HTTPS"),
    OTHER_ORIGIN("другой или нераспознанный адрес"), UNAVAILABLE("недоступно");
    private final String label;
    AccountOriginEvidence(String label){this.label=label;}
    public String label(){return label;}
    public static AccountOriginEvidence parse(String value){
        try{return valueOf(value);}catch(RuntimeException e){return UNKNOWN;}
    }
    public static boolean control(AccountSwitchPolicy.Slot slot,String expected,String resource){
        if(expected==null || !expected.equals(AccountSwitchPolicy.target(slot,expected)))return false;
        if(slot==AccountSwitchPolicy.Slot.FIREFOX)
            return (expected+":id/mozac_browser_toolbar_url_view").equals(resource)
                || (expected+":id/mozac_browser_toolbar_edit_url_view").equals(resource);
        // Chromium address resource is a diagnostic hint only, including Edge.
        return (expected+":id/url_bar").equals(resource);
    }
    private static boolean exact(String raw){
        try{URI u=new URI(raw);return "https".equalsIgnoreCase(u.getScheme()) &&
            "chatgpt.com".equalsIgnoreCase(u.getRawAuthority());}
        catch(Exception e){return false;}
    }
    public static AccountOriginEvidence classify(int count,boolean visible,boolean focused,String raw){
        if(count==0)return ABSENT;
        if(count!=1)return AMBIGUOUS;
        if(!visible)return HIDDEN;
        if(focused)return FOCUSED;
        if(raw==null)return UNAVAILABLE;
        if(raw.trim().isEmpty())return EMPTY;
        if(exact(raw))return EXACT_HTTPS;
        if(exact("https://"+raw))return SCHEME_UNSHOWN;
        return OTHER_ORIGIN;
    }
}
