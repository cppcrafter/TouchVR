package ru.cardboard.hands;
final class TouchLanguage {
    private TouchLanguage() {}
    static String text(String code,String russian,String english,String portuguese,String indonesian) {
        return "id-ID".equals(code)?indonesian:text(code,russian,english,portuguese);
    }
    static boolean valid(String code) {return "en".equals(code)||"pt-BR".equals(code)||"ru".equals(code)||"id-ID".equals(code);}
    static String text(String code,String russian,String english,String portuguese) {
        return "pt-BR".equals(code)?portuguese:"en".equals(code)?english:russian;
    }
}

