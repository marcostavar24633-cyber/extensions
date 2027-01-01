package com.projectmanagerpro;

/** Fixed, redacted diagnostic snapshot. No account data, URLs, text, package IDs or actions. */
public final class AccountSwitchDiagnostics {
    public enum Availability { AVAILABLE, UNAVAILABLE, UNCONFIGURED, UNKNOWN }
    public enum Event { IDLE, PWA_MISSING, PWA_QUERY_FAILED, PWA_SELECTED, EDITING, BLOCKED_IN_FLIGHT, LAUNCH_REQUESTED, LAUNCH_REFUSED, BROWSER_CHANGED }
    private final Availability pwa, chrome, firefox;
    private final AccountSwitchPolicy.Slot foreground;
    private final boolean accessibility, overlay, running, manualBinding;
    private final Boolean binding, inFlight;
    private final Event event;
    public AccountSwitchDiagnostics(Availability pwa, Availability chrome, Availability firefox,
      AccountSwitchPolicy.Slot foreground, boolean accessibility, boolean overlay, Boolean binding,
      Boolean inFlight, boolean running, boolean manualBinding, Event event) {
        this.pwa=pwa; this.chrome=chrome; this.firefox=firefox; this.foreground=foreground;
        this.accessibility=accessibility; this.overlay=overlay; this.binding=binding;
        this.inFlight=inFlight; this.running=running; this.manualBinding=manualBinding; this.event=event;
    }
    private String flag(Boolean value) { return value==null ? "не проверено" : value ? "да" : "нет"; }
    private String available(Availability value) {
        switch(value) {
            case AVAILABLE: return "доступно";
            case UNAVAILABLE: return "недоступно";
            case UNCONFIGURED: return "не настроено";
            default: return "не проверено";
        }
    }
    private void issue(StringBuilder b, String slot, Availability value) {
        if(value!=Availability.AVAILABLE)b.append(slot).append(": ").append(available(value)).append("\n");
    }
    public String summary() {
        int count=(pwa==Availability.AVAILABLE?1:0)+(chrome==Availability.AVAILABLE?1:0)+(firefox==Availability.AVAILABLE?1:0);
        return "Запуск: "+count+"/3 · привязка: "+flag(binding)+"\nАккаунт не проверяется; PWA/Firefox — только открытие";
    }
    public String problems() {
        StringBuilder b=new StringBuilder("UNIQUE ACCOUNT SWITCH · проблемы\n");
        issue(b,"PWA",pwa); issue(b,"Chrome",chrome); issue(b,"Firefox",firefox);
        if(!overlay)b.append("Нет разрешения поверх окон\n");
        if(!accessibility)b.append("Accessibility не подключена\n");
        if(!Boolean.TRUE.equals(binding))b.append("Активная доверенная привязка отсутствует или не проверена\n");
        if(manualBinding)b.append("Требуется ручная привязка\n");
        if(Boolean.TRUE.equals(inFlight)||event==Event.BLOCKED_IN_FLIGHT)b.append("Проверьте предыдущую отправку или жест\n");
        if(event==Event.PWA_QUERY_FAILED)b.append("Не удалось проверить список PWA\n");
        if(event==Event.LAUNCH_REFUSED)b.append("Последний запрос запуска отклонён\n");
        b.append("PWA/Firefox: автоматизация и калибровка не подтверждены\n");
        return b.toString();
    }
    public String report() {
        return "UNIQUE ACCOUNT SWITCH · диагностика\n"
          +"PWA: "+available(pwa)+"\nChrome: "+available(chrome)+"\nFirefox: "+available(firefox)
          +"\nАктивное приложение: "+(foreground==null?"не определено":foreground.name())
          +"\nAccessibility: "+flag(accessibility)+"\nПоверх окон: "+flag(overlay)
          +"\nДоверенная привязка: "+flag(binding)+"\nОтправка/жест: "+flag(inFlight)
          +"\nСессия активна: "+flag(running)+"\nРучная привязка требуется: "+flag(manualBinding)
          +"\nПоследнее событие: "+event.name()
          +"\nАккаунт, сессия браузера и содержимое чата не проверяются.\n"+problems();
    }
}
