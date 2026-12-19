package io.xixi.go447.local;
import java.util.regex.*;
/** Only line 2 identifies a choice. Range and scene freshness belong to the trusted consumer. */
final class BrainReply {
    private static final Pattern CHOICE=Pattern.compile("选择：【(?:观望|选([1-9][0-9]?))】");
    private static boolean space(int n){return Character.isWhitespace(n)||Character.isSpaceChar(n);}
    private static boolean body(String line,String prefix,int max){
        if(!line.startsWith(prefix)||line.length()<=prefix.length())return false;
        String s=line.substring(prefix.length());
        if(space(s.codePointAt(0))||space(s.codePointBefore(s.length()))||s.codePointCount(0,s.length())>max)return false;
        for(int i=0;i<s.length();){
            int c=s.codePointAt(i),type=Character.getType(c);
            if(type==Character.CONTROL||type==Character.FORMAT||type==Character.SURROGATE||type==Character.PRIVATE_USE
               ||c==0x2028||c==0x2029||c>=0xfdd0&&c<=0xfdef||(c&0xffff)>=0xfffe)return false;
            i+=Character.charCount(c);
        }
        return true;
    }
    static int choice(String answer){
        if(!DailyInbox.text(answer,512))return -1;
        String[] lines=answer.split("\n",-1);
        if(lines.length!=3||!body(lines[0],"吐槽：",40)||!body(lines[2],"首评：",80))return -1;
        Matcher m=CHOICE.matcher(lines[1]);
        if(!m.matches())return -1;
        return m.group(1)==null?0:Integer.parseInt(m.group(1));
    }
    static boolean valid(String answer){return choice(answer)>=0;}
}
