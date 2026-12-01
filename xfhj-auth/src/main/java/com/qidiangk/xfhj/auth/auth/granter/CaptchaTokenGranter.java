package com.qidiangk.xfhj.auth.auth.granter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.qidiangk.xfhj.common.constants.CacheNames;
import com.qidiangk.xfhj.platform.exception.throwable.BusinessException;
import com.qidiangk.xfhj.platform.redis.cache.RedisService;
import com.qidiangk.xfhj.platform.util.Fc;
import com.qidiangk.xfhj.platform.util.StringUtil;
import com.qidiangk.xfhj.auth.auth.AuthUserInfo;
import com.qidiangk.xfhj.auth.auth.TokenGranter;
import com.qidiangk.xfhj.auth.dto.TokenParameter;
import com.qidiangk.xfhj.auth.utils.TokenUtil;
import com.qidiangk.xfhj.user.api.dto.CoreUserDTO;

import static com.qidiangk.xfhj.auth.auth.granter.CaptchaTokenGranter.GRANT_TYPE;

/**
 * 验证码登录默认实现类
 *
 * @author 郭丁志
 **/
@Component(GRANT_TYPE)
public class CaptchaTokenGranter implements TokenGranter {

	public static final String GRANT_TYPE = "captcha";

	@Autowired
	private RedisService redisService;
	@Autowired
	private PasswordTokenGranter passwordTokenGranter;
	@Autowired(required = false)
	private AuthUserInfo authUserInfo;

	@Override
	public CoreUserDTO grant(TokenParameter tokenParameter) {

		String key = tokenParameter.getCaptchaKey();
		String code = tokenParameter.getCaptchaCode();
		// 获取验证码
		String redisCode = redisService.valueOps(String.class).get(CacheNames.CAPTCHA_KEY + key);
		// 判断验证码
		if (code == null || !StringUtil.equalsIgnoreCase(redisCode, code)) {
			throw new BusinessException(TokenUtil.CAPTCHA_NOT_CORRECT);
		}

		if (Fc.notNull(authUserInfo)){
			if (Fc.isNoneBlank(tokenParameter.getLoginId(), tokenParameter.getPassWord())) {
				return authUserInfo.getCaptchaUserInfo(tokenParameter);
			}
		}else {
			return passwordTokenGranter.grant(tokenParameter);
		}

		return null;
	}
}
