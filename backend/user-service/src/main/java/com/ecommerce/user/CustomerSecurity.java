package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import jakarta.servlet.http.*;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.*;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.ecommerce.user.CustomerErrors.check;

@RestController
@RequestMapping(value="/api/auth",headers="X-Customer-Request=1")
class CustomerSecurity {
    private static final String ALPHABET="23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    static final String KEY="customer.captcha";
    record Image(String id,String src) {}
    record Challenge(String id,String answer,long expiry) {}
    private record Failures(int count,long until) {}
    private final Map<Long,Failures> failures=new ConcurrentHashMap<>();
    private final SecureRandom random=new SecureRandom();
    private final Clock clock;
    CustomerSecurity(ObjectProvider<Clock> clocks) { clock=clocks.getIfUnique(Clock::systemUTC); }
    long now() { return clock.millis(); }

    @GetMapping("/captcha")
    ApiResponse<Image> captcha(HttpServletRequest req,HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control","no-store");
        var image=new BufferedImage(155,52,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        var code=new StringBuilder();
        try {
            g.setColor(new Color(239,245,252));
            g.fillRect(0,0,155,52);
            g.setColor(new Color(179,199,219));
            for(int i=0;i<8;i++) g.drawLine(0,random.nextInt(52),155,random.nextInt(52));
            g.setFont(new Font(Font.MONOSPACED,Font.BOLD,32));
            for(int i=0;i<5;i++) {
                char c=ALPHABET.charAt(random.nextInt(ALPHABET.length()));
                code.append(c);
                g.setColor(new Color(15,40+random.nextInt(70),110));
                g.drawString(String.valueOf(c),9+29*i,34+random.nextInt(10));
            }
        } finally { g.dispose(); }
        var png=new ByteArrayOutputStream();
        ImageIO.write(image,"png",png);
        var challenge=new Challenge(UUID.randomUUID().toString(),code.toString(),now()+120_000);
        req.getSession().setAttribute(KEY,challenge);
        return ApiResponse.ok(new Image(challenge.id(),"data:image/png;base64,"+Base64.getEncoder().encodeToString(png.toByteArray())));
    }

    void verify(HttpServletRequest req,String id,String code) {
        HttpSession session=req.getSession(false);
        check(session!=null,"请刷新图形验证码");
        synchronized(org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            Challenge c=(Challenge)session.getAttribute(KEY);
            check(c!=null && c.id().equals(id),"请刷新图形验证码");
            session.removeAttribute(KEY);
            check(c.expiry()>now() && code!=null && c.answer().equalsIgnoreCase(code.strip()),"图形验证码错误或已过期");
        }
    }

    // 以数据库账户 ID 合并用户名和邮箱登录。compute 使同一账户的检查和计数原子执行。
    void authenticate(long uid,BooleanSupplier matches) {
        Failures result=failures.compute(uid,(key,old)->{
            if(old!=null && old.count()>=5) {
                if(now()<old.until()) return old;
                old=null;
            }
            if(matches.getAsBoolean()) return null;
            int count=old==null?1:old.count()+1;
            return new Failures(count,count==5?now()+900_000:0);
        });
        if(result!=null && result.count()>=5)
            throw new ResponseStatusException(HttpStatus.LOCKED,"连续 5 次登录失败，账户已锁定，请在锁定满 15 分钟后重试");
        check(result==null,"用户名或密码不正确");
    }
}
