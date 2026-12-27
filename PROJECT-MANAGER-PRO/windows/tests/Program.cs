using ProjectManagerPro;
using static ProjectManagerPro.ModelRecommendation;
var cases = new (string Reply, Level? Expected)[] {
 ("Готово.\nMODEL_NEXT: INSTANT",Level.Instant),
 ("MODEL_NEXT: LOW\r\n",Level.Low),
 ("MODEL_NEXT: MEDIUM",Level.Medium),
 ("MODEL_NEXT: HIGH",Level.High),
 ("MODEL_NEXT: EXTRA_HIGH",Level.ExtraHigh),
 ("MODEL_NEXT: STOP",Level.Stop),
 ("MODEL_NEXT: MEDIUM\nПродолжай",null),
 ("MODEL_NEXT: INSTANT\nMODEL_NEXT: HIGH",null),
 ("> MODEL_NEXT: INSTANT",null),
 ("```\nMODEL_NEXT: INSTANT\n```",null),
 ("```\nMODEL_NEXT: INSTANT",null),
 ("model_next: instant",null),
 ("MODEL_NEXT: UNKNOWN",null),
 ("MODEL_NEXT: INSTANT extra",null),
 ("```\n~~~\nMODEL_NEXT: INSTANT",null),
 ("```\nMODEL_NEXT: HIGH\n```\nMODEL_NEXT: INSTANT",Level.Instant),
 ("",null)
};
foreach(var (reply,expected) in cases)if(Parse(reply)!=expected)throw new Exception("Unexpected recommendation result");
var labels=new (string LabelText,Level? Expected)[]{
 ("6.2 Sol Instant",Level.Instant),("6.2 Sol Средний",Level.Medium),
 ("GPT-6.2 Sol High",Level.High),("Средний",null),("6.2 Sol Medium extra",null),("gpt-6.2-sol",null)
};
foreach(var (label,expected) in labels)if(Label(label)!=expected)throw new Exception("Unexpected label result");
Console.WriteLine($"Passed {cases.Length+labels.Length} recommendation cases.");
