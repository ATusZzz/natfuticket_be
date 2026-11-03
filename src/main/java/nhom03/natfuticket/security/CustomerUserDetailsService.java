package nhom03.natfuticket.security;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.repository.AccountRepository;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CustomerUserDetailsService implements UserDetailsService {

    private final AccountRepository accountRepository;

    @Override
    @Transactional(readOnly = true)
    public CustomerUserDetails loadUserByUsername(String email) {
        if (email == null || email.isBlank()) {
            throw new UsernameNotFoundException("Không tìm thấy tài khoản");
        }

        return new CustomerUserDetails(
                accountRepository.findByEmailIgnoreCase(email.strip())
                        .orElseThrow(() ->
                                new UsernameNotFoundException("Không tìm thấy tài khoản"))
        );
    }

    @Transactional(readOnly = true)
    public CustomerUserDetails loadUserByAccountId(Long accountId) {
        return new CustomerUserDetails(
                accountRepository.findById(accountId)
                        .orElseThrow(() ->
                                new UsernameNotFoundException("Không tìm thấy tài khoản"))
        );
    }
}
