package com.ecommerce.user;

import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.*;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static com.ecommerce.user.CustomerErrors.check;

// 单实例临时凭证，分工 1 提供统一验证服务后替换此类。重启即失效。
@Service
class CustomerProofs {
    record Reset(long id,String hash,String email) {}
    private record Ticket(String code, Instant expires, Reset reset) {}
    private final Map<String,Ticket> tickets=new HashMap<>();
    private final Map<String,Integer> attempts=new HashMap<>();
    private final SecureRandom random=new SecureRandom();
    private final ObjectProvider<MailSender> sender;
    private final String from;

    CustomerProofs(ObjectProvider<MailSender> sender,@Value("${customer.mail.from:${spring.mail.username:}}") String from) {
        this.sender=sender;
        this.from=from;
    }

    private synchronized void issue(String key,Ticket ticket) {
        Instant now=Instant.now();
        tickets.entrySet().removeIf(e->!now.isBefore(e.getValue().expires()));
        attempts.keySet().retainAll(tickets.keySet());
        if(tickets.size()>=5000 || (tickets.containsKey(key)
            && now.isBefore(tickets.get(key).expires().minusSeconds(540))))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"请稍后再申请邮件");
        tickets.put(key,ticket);
        attempts.remove(key);
    }
    private void send(String address,String subject,String code) {
        var mail=new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(address);
        mail.setSubject(subject);
        mail.setText("您的"+subject+"为 "+code+" ，10 分钟内有效，仅限一次使用。如非本人操作请忽略。");
        try {
            var service=sender.getIfAvailable();
            if(service!=null && !from.isBlank()) {
                service.send(mail);
                return;
            }
        } catch(MailException ignored) {
            // 不将邮件正文或传输异常中的敏感信息传给客户端。
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"邮件服务未配置或暂不可用");
    }
    void sendCode(String email) {
        String code=String.valueOf(100000+random.nextInt(900000));
        issue("verify:"+email,new Ticket(code,Instant.now().plusSeconds(600),null));
        send(email,"邮箱验证码",code);
    }
    synchronized void verify(String email,String code) {
        String key="verify:"+email;
        Ticket t=tickets.get(key);
        if(t==null || !Instant.now().isBefore(t.expires()) || !t.code().equals(code)) {
            if(t!=null && attempts.merge(key,1,Integer::sum)>=5) tickets.remove(key);
            check(false,"验证码错误或已失效");
        }
        tickets.remove(key);
        attempts.remove(key);
    }
    void sendReset(String email,Optional<Reset> user) {
        if(sender.getIfAvailable()==null || from.isBlank())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"邮件服务未配置");
        String token=UUID.randomUUID().toString();
        issue("reset:"+email,new Ticket(token,Instant.now().plusSeconds(600),user.orElse(null)));
        if(user.isPresent()) send(email,"密码重置令牌",token);
    }
    synchronized Reset consume(String token) {
        var it=tickets.values().iterator();
        while(it.hasNext()) {
            Ticket ticket=it.next();
            if(ticket.reset()!=null && ticket.code().equals(token) && Instant.now().isBefore(ticket.expires())) {
                it.remove();
                return ticket.reset();
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"重置令牌无效或已过期");
    }
}
