import java.lang.reflect.Method;
import java.util.*;

/** The time of the spoken-number pass alone, read from the installed debug APK (ART), no user data. */
public class NumbersBench {
    static final String[] FR = {
        "Bonjour à tous, petit point sur la journée de travail avec toute l'équipe.",
        "Nous avons compté mille soixante-cinq personnes dans la salle ce matin.",
        "Le sac pèse trois virgule cinq kilos et il coûte vingt-trois euros.",
        "Je voudrais que chacun relise le document avant la fin de la semaine, s'il vous plaît.",
        "Le rendez-vous est à quatorze heures trente, le sept décembre.",
        "Ensuite nous avons parlé du projet, des vacances et de la prochaine réunion."};
    static final String[] EN = {
        "Hello everyone, here is a short update about the work of the team today.",
        "We counted one thousand sixty five people in the room this morning.",
        "The bag costs five dollars and we have fifteen tickets left for tonight.",
        "Please read the whole document again before the end of the week.",
        "The meeting is on December seven at two thirty PM in the main room.",
        "Then we talked about the project, the holidays and the next meeting."};

    static String text(String[] lines, int words) {
        StringBuilder b = new StringBuilder(); int n = 0;
        for (int i = 0; n < words; i++) { String l = lines[i % lines.length]; b.append(l).append(' '); n += l.split(" ").length; }
        return b.toString();
    }

    public static void main(String[] a) throws Exception {
        Class<?> c = Class.forName("dev.pivisolutions.dictus.core.numbers.SpokenNumbers");
        Object o = c.getField("INSTANCE").get(null);
        Method m = c.getMethod("outcome", String.class, String.class, List.class);
        Method t = m.getReturnType().getMethod("getText");
        System.out.println("sample: " + t.invoke(m.invoke(o, FR[1] + " " + FR[2] + " " + FR[4], "fr", Collections.emptyList())));
        System.out.println("sample: " + t.invoke(m.invoke(o, EN[1] + " " + EN[2] + " " + EN[4], "en", Collections.emptyList())));
        String only = String.join(" ", Collections.nCopies(750, "vingt-trois"));
        Object[][] cases = {{"fr 1500 words (~10 min)", text(FR, 1500), "fr"}, {"en 1500 words (~10 min)", text(EN, 1500), "en"},
            {"fr 150 words (~1 min)", text(FR, 150), "fr"}, {"fr worst: 1500 number words in one run", only, "fr"}};
        for (Object[] k : cases) {
            long[] ns = new long[15];
            for (int i = 0; i < ns.length; i++) {
                long s = System.nanoTime(); m.invoke(o, k[1], k[2], Collections.emptyList()); ns[i] = System.nanoTime() - s;
            }
            long first = ns[0]; Arrays.sort(ns);
            System.out.printf(Locale.ROOT, "%-40s chars=%d first=%.1f ms median=%.1f ms max=%.1f ms%n", k[0], ((String) k[1]).length(), first / 1e6, ns[7] / 1e6, ns[14] / 1e6);
        }
    }
}
