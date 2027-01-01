package com.projectmanagerpro;

/** Local mailbox label validation only. Never resolves or authenticates Google accounts. */
public final class AccountMailPolicy {
    private AccountMailPolicy(){}
    public static String normalize(String value) {
        if(value==null)return null;
        String s=value.trim();
        if(s.isEmpty())return "";
        if(s.length()>254)return null;
        int at=s.indexOf('@');
        if(at<=0 || at!=s.lastIndexOf('@') || at>64 || at==s.length()-1)return null;
        String local=s.substring(0,at), domain=s.substring(at+1);
        if(!local.matches("[A-Za-z0-9!#$%&'*+/=?^_`{|}~.-]+") || local.startsWith(".") || local.endsWith(".") || local.contains(".."))return null;
        String[] parts=domain.split("\\.",-1);
        if(parts.length<2)return null;
        for(String part:parts)if(!part.matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"))return null;
        return s;
    }
    public static boolean configured(String value) {
        String v=normalize(value);
        return v!=null && !v.isEmpty();
    }
    public static String status(int count, Boolean available) {
        if(count<0||count>3)throw new IllegalArgumentException("count");
        return "Gmail: "+(available==null?"не проверено":available?"доступно":"недоступно")+" · почта "+count+"/3 · выбор ящика вручную";
    }
    public static String problems(int count, Boolean available) {
        if(count<0||count>3)throw new IllegalArgumentException("count");
        StringBuilder b=new StringBuilder("Gmail · ");
        if(!Boolean.TRUE.equals(available))b.append(available==null?"доступность не проверена; ":"приложение недоступно; ");
        if(count!=3)b.append("не все почты заданы; ");
        return b.append("конкретный почтовый ящик подтверждается вручную.").toString();
    }
}
