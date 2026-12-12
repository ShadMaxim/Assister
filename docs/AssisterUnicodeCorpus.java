import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Locale;
class AssisterUnicodeCorpus {
 public static void main(String[] args) {
  var hex = HexFormat.of();
  for (int c=1; c<=Character.MAX_CODE_POINT; c++) {
   if (c>=0xD800 && c<=0xDFFF) continue;
   String source=new String(Character.toChars(c));
   String lower=source.toLowerCase(Locale.ROOT);
   if (!source.equals(lower)) System.out.println(hex.formatHex(source.getBytes(StandardCharsets.UTF_8))+" "+hex.formatHex(lower.getBytes(StandardCharsets.UTF_8)));
  }
  for (String source : new String[]{"ΟΣ", "ΟΣΑ", "İSTANBUL", "A\u030A"}) {
   String lower=source.toLowerCase(Locale.ROOT);
   System.out.println(hex.formatHex(source.getBytes(StandardCharsets.UTF_8))+" "+hex.formatHex(lower.getBytes(StandardCharsets.UTF_8)));
  }
 }
}
