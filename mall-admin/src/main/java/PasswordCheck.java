import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;


public class PasswordCheck {
    public static void main(String[] args) {
//        String encodedPassword = "$2a$10$.E1FokumK5GIXWgKlg.Hc.i/0/2.qdAwYFL1zc5QHdyzpXOr38RZO";
        String encodedPassword = "$2a$10$V.Uqzl0.iTJ5NB7lqsjbY.F1ZodPWh4/QGrtAzw3MIBYgEIJGbQ6a";
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        System.out.println(encoder.matches("123456", encodedPassword)); // 输出 true
        System.out.println(encoder.encode("123456")); // 输出加密后的密码
    }
}
