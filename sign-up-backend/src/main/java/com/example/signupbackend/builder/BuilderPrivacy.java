package com.example.signupbackend.builder;

import com.example.signupbackend.service.AiSensitiveDataService;
import com.example.signupbackend.service.EventRegulationDocumentService.Block;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Private upload stays local. Mask before splitting into evidence, passages or JSON values. */
final class BuilderPrivacy {
    private BuilderPrivacy() {}

    // Keep line and block boundaries while detecting fields split over two Word paragraphs or pages.
    private static final Pattern PRIVATE = Pattern.compile(
            "(?:联\\s*系\\s*人|经办人|收款人|联系方式)\\s*:?\\s*[\\p{IsHan}]{2,6}"
            + "|(?:账户名称|开户行名称|银行户名|收款账号|银行账号)\\s*:\\s*[^,。;\\r\\n]{1,100}"
            + "|(?<![0-9])(?:[0-9][\\s-]{0,3}){9,30}[0-9][xX]?(?:\\h*[\\p{IsHan}]{2,4}(?=[,。;、)\\r\\n]|$))?"
            + "|[a-zA-Z0-9._%+\\-]{1,64}\\s*@\\s*[a-zA-Z0-9.\\-]{1,90}\\.[a-zA-Z]{2,24}");
    private static final Pattern MASK = Pattern.compile("\\u2588+");

    static List<Block> blocks(List<Block> blocks, AiSensitiveDataService service) {
        var joined = new StringBuilder();
        for (Block b : blocks) joined.append(b.text()).append('\n');
        String masked = maskFields(joined.toString());
        var safe = new ArrayList<Block>(blocks.size());
        int start = 0;
        for (Block b : blocks) {
            int end = start + b.text().length();
            safe.add(new Block(b.page(), b.location(), finish(masked.substring(start,end),service)));
            start = end + 1;
        }
        return safe;
    }

    static String text(String value, AiSensitiveDataService service) {
        return finish(maskFields(value),service);
    }

    private static String maskFields(String original) {
        // Width folding is one-to-one here. Full NFKC on the entire document could move source offsets.
        var normalized = new StringBuilder(original);
        for (int i=0; i<normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (ch >= '！' && ch <= '～') normalized.setCharAt(i, (char) (ch - 0xFEE0));
            else if (ch == '　' || ch == '\u00a0') normalized.setCharAt(i,' ');
        }
        var result = new StringBuilder(original);
        var match = PRIVATE.matcher(normalized);
        while (match.find()) {
            for (int i=match.start(); i<match.end(); i++)
                if ("\n\r\t".indexOf(original.charAt(i)) < 0) result.setCharAt(i,'█');
        }
        return result.toString();
    }

    private static String finish(String masked, AiSensitiveDataService service) {
        String value = MASK.matcher(masked).replaceAll("[信息已隐藏]");
        String normalized = Normalizer.normalize(value,Normalizer.Form.NFKC);
        String filtered = service.redactMiniapp(normalized);
        return normalized.equals(filtered) ? value : filtered;
    }
}
