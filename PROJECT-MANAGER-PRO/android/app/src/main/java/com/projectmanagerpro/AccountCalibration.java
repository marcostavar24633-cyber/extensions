package com.projectmanagerpro;

/** Saved observation only. This type has no authority to bind, send, or choose a model. */
public final class AccountCalibration {
    public enum Result { UNCONFIGURED, NO_WINDOW, WRONG_WINDOW, BUSY, TREE_UNAVAILABLE, WINDOW_CHANGED,
        ORIGIN_UNVERIFIED, BIND_REQUIRED, EDITOR_UNCERTAIN, OBSERVED }
    public final Result result;
    public final int editors, clickables, addressHints, sends;
    public final AccountOriginEvidence origin;
    private AccountCalibration(Result result, int editors, int clickables, int addressHints, int sends) {
        this(result,editors,clickables,addressHints,sends,AccountOriginEvidence.UNKNOWN);
    }
    private AccountCalibration(Result result,int editors,int clickables,int addressHints,int sends,AccountOriginEvidence origin){
        this.origin=origin==null?AccountOriginEvidence.UNKNOWN:origin;
        this.result=result; this.editors=bounded(editors); this.clickables=bounded(clickables);
        this.addressHints=bounded(addressHints); this.sends=bounded(sends);
    }
    private static int bounded(int number){return Math.max(0,Math.min(5000,number));}
    public static AccountCalibration rejected(Result result) {
        return new AccountCalibration(result,0,0,0,0);
    }
    public static AccountCalibration observe(AccountSwitchPolicy.Slot slot, boolean verifiedOrigin, boolean bound,
      int editors,int clickables,int addressHints,int sends){
        Result r;
        // Never accept origin/binding claims from non-Chrome probes.
        if(slot!=AccountSwitchPolicy.Slot.CHROME || !verifiedOrigin)r=Result.ORIGIN_UNVERIFIED;
        else if(!bound)r=Result.BIND_REQUIRED;
        else if(editors!=1 || sends!=1)r=Result.EDITOR_UNCERTAIN;
        else r=Result.OBSERVED;
        return new AccountCalibration(r,editors,clickables,addressHints,slot==AccountSwitchPolicy.Slot.CHROME && verifiedOrigin?sends:0);
    }
    public boolean recordable(){
        return result==Result.ORIGIN_UNVERIFIED || result==Result.BIND_REQUIRED ||
            result==Result.EDITOR_UNCERTAIN || result==Result.OBSERVED;
    }
    public static AccountCalibration restore(AccountSwitchPolicy.Slot slot,String name,int editors,int clickables,int hints,int sends){
        try {
            Result r=Result.valueOf(name);
            if(slot!=AccountSwitchPolicy.Slot.CHROME && (r!=Result.ORIGIN_UNVERIFIED || sends!=0))return null;
            if(editors<0||editors>5000||clickables<0||clickables>5000||hints<0||hints>5000||sends<0||sends>5000)return null;
            if(r==Result.OBSERVED && (editors!=1||sends!=1))return null;
            if(r==Result.EDITOR_UNCERTAIN && editors==1 && sends==1)return null;
            AccountCalibration value=new AccountCalibration(r,editors,clickables,hints,sends);
            return value.recordable()?value:null;
        }catch(RuntimeException e){return null;}
    }
    public AccountCalibration withOriginEvidence(AccountOriginEvidence evidence){
        return new AccountCalibration(result,editors,clickables,addressHints,sends,evidence);
    }
    public String label(){
        switch(result){
            case UNCONFIGURED:return "приложение не настроено";
            case NO_WINDOW:return "активное окно не найдено";
            case WRONG_WINDOW:return "открыто другое приложение";
            case BUSY:return "остановите сессию и проверьте отправку";
            case TREE_UNAVAILABLE:return "дерево недоступно или неполное";
            case WINDOW_CHANGED:return "окно изменилось, повторите вручную";
            case ORIGIN_UNVERIFIED:return "адрес не подтверждён · только диагностика";
            case BIND_REQUIRED:return "адрес подтверждён · нужна ручная привязка";
            case EDITOR_UNCERTAIN:return "структура редактора неоднозначна";
            case OBSERVED:return "структура наблюдалась · не разрешение на действия";
            default:return "не проверено";
        }
    }
    public String report(){
        return label()+(recordable()?" · редакторы="+editors+", кнопки="+clickables+", признаки строки адреса="+addressHints+", отправка="+sends+", адрес: "+origin.label():"");
    }
}
