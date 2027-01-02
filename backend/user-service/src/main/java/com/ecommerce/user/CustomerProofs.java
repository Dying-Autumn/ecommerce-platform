package com.ecommerce.user;

import com.ecommerce.common.redis.RedisConstants;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mail.*;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static com.ecommerce.user.CustomerErrors.check;

// 优先使用 Redis 存储临时凭证（支持多实例与重启不丢失）；未启用 Redis 时退回单进程内存（仅供单测/离线开发）。
@Service
class CustomerProofs {
    record Reset(long id,String hash,String email) {}
    private record Ticket(String code, Instant expires, Reset reset) {}
    private final Map<String,Ticket> tickets=new HashMap<>();
    private final Map<String,Integer> attempts=new HashMap<>();
    private final SecureRandom random=new SecureRandom();
    private final ObjectProvider<MailSender> sender;
    private final String from;
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final boolean redisEnabled;

    CustomerProofs(
        ObjectProvider<MailSender> sender,
        @Value("${customer.mail.from:${spring.mail.username:}}") String from,
        ObjectProvider<StringRedisTemplate> redisProvider,
        @Value("${app.redis.enabled:false}") boolean redisEnabled
    ) {
        this.sender=sender;
        this.from=from;
        this.redisProvider=redisProvider;
        this.redisEnabled=redisEnabled;
    }

    private StringRedisTemplate redis() {
        return redisEnabled ? redisProvider.getIfAvailable() : null;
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
        var r=redis();
        if(r!=null) {
            String cdKey=RedisConstants.emailCodeCooldownKey(email);
            String codeKey=RedisConstants.emailCodeKey(email);
            String attKey=RedisConstants.emailCodeAttemptsKey(email);
            Boolean acquired=r.opsForValue().setIfAbsent(cdKey,"1",RedisConstants.TTL_EMAIL_COOLDOWN);
            if(!Boolean.TRUE.equals(acquired))
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"请稍后再申请邮件");
            r.opsForValue().set(codeKey,code,RedisConstants.TTL_EMAIL_CODE);
            r.delete(attKey);
            try {
                send(email,"邮箱验证码",code);
            } catch(RuntimeException ex) {
                r.delete(List.of(cdKey,codeKey));
                throw ex;
            }
            return;
        }
        issue("verify:"+email,new Ticket(code,Instant.now().plusSeconds(600),null));
        send(email,"邮箱验证码",code);
    }
    void verify(String email,String code) {
        var r=redis();
        if(r!=null) {
            String codeKey=RedisConstants.emailCodeKey(email);
            String attKey=RedisConstants.emailCodeAttemptsKey(email);
            String expected=r.opsForValue().get(codeKey);
            if(expected==null || !expected.equals(code)) {
                if(expected!=null) {
                    Long count=r.opsForValue().increment(attKey);
                    r.expire(attKey,RedisConstants.TTL_EMAIL_CODE);
                    if(count!=null && count>=RedisConstants.EMAIL_CODE_MAX_ATTEMPTS)
                        r.delete(List.of(codeKey,attKey));
                }
                check(false,"验证码错误或已失效");
            }
            r.delete(List.of(codeKey,attKey));
            return;
        }
        synchronized(this) {
            String key="verify:"+email;
            Ticket t=tickets.get(key);
            if(t==null || !Instant.now().isBefore(t.expires()) || !t.code().equals(code)) {
                if(t!=null && attempts.merge(key,1,Integer::sum)>=5) tickets.remove(key);
                check(false,"验证码错误或已失效");
            }
            tickets.remove(key);
            attempts.remove(key);
        }
    }
    void sendReset(String email,Optional<Reset> user) {
        if(sender.getIfAvailable()==null || from.isBlank())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"邮件服务未配置");
        String token=UUID.randomUUID().toString();
        var r=redis();
        if(r!=null) {
            String cdKey=RedisConstants.passwordResetCooldownKey(email);
            Boolean acquired=r.opsForValue().setIfAbsent(cdKey,"1",RedisConstants.TTL_EMAIL_COOLDOWN);
            if(!Boolean.TRUE.equals(acquired))
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"请稍后再申请邮件");
            if(user.isPresent()) {
                Reset u=user.get();
                String resetKey=RedisConstants.passwordResetKey(token);
                r.opsForValue().set(resetKey,u.id()+"\n"+u.hash()+"\n"+u.email(),RedisConstants.TTL_PASSWORD_RESET);
                try {
                    send(email,"密码重置令牌",token);
                } catch(RuntimeException ex) {
                    r.delete(List.of(cdKey,resetKey));
                    throw ex;
                }
            }
            return;
        }
        issue("reset:"+email,new Ticket(token,Instant.now().plusSeconds(600),user.orElse(null)));
        if(user.isPresent()) send(email,"密码重置令牌",token);
    }
    Reset consume(String token) {
        var r=redis();
        if(r!=null) {
            if(token==null || token.isBlank())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"重置令牌无效或已过期");
            String raw=r.opsForValue().getAndDelete(RedisConstants.passwordResetKey(token));
            if(raw==null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"重置令牌无效或已过期");
            String[] parts=raw.split("\n",3);
            if(parts.length!=3)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"重置令牌无效或已过期");
            return new Reset(Long.parseLong(parts[0]),parts[1],parts[2]);
        }
        synchronized(this) {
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
}
