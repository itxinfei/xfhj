package com.qidiangk.xfhj.system.service.tenant.impl;

import cn.hutool.core.util.NumberUtil;
import com.qidiangk.xfhj.system.dbs.entity.role.CoreRoleFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.qidiangk.xfhj.common.constants.CacheNames;
import com.qidiangk.xfhj.common.enums.UserTypeEnum;
import org.springframework.transaction.annotation.Transactional;
import com.qidiangk.xfhj.platform.auth.utils.ShieldUtil;
import com.qidiangk.xfhj.platform.dbs.service.impl.BaseServiceImpl;
import com.qidiangk.xfhj.platform.dbs.support.Wrappers;
import com.qidiangk.xfhj.platform.exception.JpowerError;
import com.qidiangk.xfhj.platform.exception.JpowerAssert;
import com.qidiangk.xfhj.platform.redis.cache.CacheUtil;
import com.qidiangk.xfhj.platform.rsp.Pg;
import com.qidiangk.xfhj.platform.rsp.R;
import com.qidiangk.xfhj.platform.util.Fc;
import com.qidiangk.xfhj.platform.util.StringUtil;
import com.qidiangk.xfhj.platform.util.WebUtil;
import com.qidiangk.xfhj.system.dbs.dao.dict.CoreDictDao;
import com.qidiangk.xfhj.system.dbs.dao.org.CoreOrgDao;
import com.qidiangk.xfhj.system.dbs.dao.role.CoreFunctionDao;
import com.qidiangk.xfhj.system.dbs.dao.role.CoreRoleDao;
import com.qidiangk.xfhj.system.dbs.dao.role.CoreRoleFunctionDao;
import com.qidiangk.xfhj.system.dbs.dao.tenant.CoreTenantDao;
import com.qidiangk.xfhj.system.dbs.dao.tenant.mapper.CoreTenantMapper;
import com.qidiangk.xfhj.system.dbs.entity.dict.CoreDict;
import com.qidiangk.xfhj.system.dbs.entity.org.CoreOrg;
import com.qidiangk.xfhj.system.dbs.entity.role.CoreRole;
import com.qidiangk.xfhj.system.dbs.entity.tenant.CoreTenant;
import com.qidiangk.xfhj.system.service.tenant.TenantService;
import com.qidiangk.xfhj.system.vo.SelectVO;
import com.qidiangk.xfhj.system.vo.TenantCreateVO;
import com.qidiangk.xfhj.system.vo.TenantInfoVO;
import com.qidiangk.xfhj.system.api.tenant.TenantDeleteGuard;
import com.qidiangk.xfhj.user.api.dto.CoreUserDTO;
import com.qidiangk.xfhj.user.api.feign.UserClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.*;
import java.util.stream.Collectors;

import static com.qidiangk.xfhj.common.constants.ServiceCodeConstants.CODE_EXIST;
import static com.qidiangk.xfhj.common.constants.ServiceCodeConstants.DOMAIN_EXIST;
import static com.qidiangk.xfhj.common.constants.ServiceCodeConstants.SAVE_FAILURE;
import static com.qidiangk.xfhj.platform.dbs.tenant.TenantConstant.DEFAULT_TENANT_CODE;
import static com.qidiangk.xfhj.platform.dbs.tenant.TenantConstant.TENANT_ACCOUNT_NUMBER;
import static com.qidiangk.xfhj.platform.dbs.tenant.TenantConstant.getLicenseKey;
import static com.qidiangk.xfhj.platform.dbs.tenant.TenantConstant.tenantCode;
import static com.qidiangk.xfhj.platform.constants.JpowerConstants.TOP_CODE;

/**
 * 租户业务实现
 * 
 * @author mr.g
 */
@Service
@RequiredArgsConstructor
public class TenantServiceImpl extends BaseServiceImpl<CoreTenantMapper, CoreTenant> implements TenantService {

    private final CoreTenantDao tenantDao;
    private final CoreOrgDao orgDao;
    private final CoreRoleDao roleDao;
    private final CoreFunctionDao functionDao;
    private final CoreRoleFunctionDao roleFunctionDao;
    private final CoreDictDao dictDao;
    private final UserClient userClient;
    private final ObjectProvider<TenantDeleteGuard> tenantDeleteGuard;

    @Override
    public boolean updateById(CoreTenant tenant){
		if (Fc.isNotBlank(tenant.getDomain())) {
			CoreTenant coreTenant = tenantDao.getOneByField(CoreTenant::getDomain,tenant.getDomain());
			JpowerAssert.notTrue(Fc.notNull(coreTenant) && !NumberUtil.equals(coreTenant.getId(),tenant.getId()), JpowerError.Business, DOMAIN_EXIST);
		}

        tenant.setTenantCode(null);
        if (Fc.notNull(tenant.getExpireTime()) || Fc.notNull(tenant.getAccountNumber())){
            CoreTenant coreTenant = tenantDao.getById(tenant.getId());
            Date expireTime = Fc.isNull(tenant.getExpireTime()) ? coreTenant.getExpireTime() : tenant.getExpireTime();
            Integer accountNumber = Fc.isNull(tenant.getAccountNumber()) ? coreTenant.getAccountNumber() : tenant.getAccountNumber();
            tenant.setLicenseKey(getLicenseKey(accountNumber,expireTime));
        }

		CacheUtil.clear(CacheNames.TENANT_KEY);
        return tenantDao.updateById(tenant);
    }

	@Override
	public boolean removeByIds(List<Long> ids) {
		List<CoreTenant> tenants = ids.stream()
				.map(tenantDao::getById)
				.filter(Objects::nonNull)
				.toList();
        JpowerAssert.isTrue(tenants.stream().noneMatch(tenant ->
                        Fc.equalsValue(DEFAULT_TENANT_CODE, tenant.getTenantCode())),
                JpowerError.Business, "平台默认租户不能删除");
        tenants.forEach(tenant -> JpowerAssert.isTrue(Fc.equalsValue(0, tenant.getEnabled()),
                JpowerError.Business, "租户 " + tenant.getTenantCode() + " 未停用，请先停用再删除"));

		List<String> tenantCodes = tenants.stream()
				.map(CoreTenant::getTenantCode)
				.filter(Fc::isNotBlank)
				.distinct()
				.toList();
		TenantDeleteGuard guard = tenantDeleteGuard.getIfAvailable();
		if (guard != null) {
			guard.assertDeletable(tenantCodes);
		}

		CacheUtil.clear(CacheNames.TENANT_KEY);

        if (Fc.isNotEmpty(tenantCodes)) {
            orgDao.remove(Wrappers.getQueryWrapper().in(CoreOrg::getTenantCode, tenantCodes));
            List<Long> roleIds = roleDao.listIdByTenantCodes(tenantCodes);
            if (Fc.isNotEmpty(roleIds)) {
                roleFunctionDao.remove(Wrappers.getQueryWrapper().in(CoreRoleFunction::getRoleId, roleIds));
            }
            roleDao.remove(Wrappers.getQueryWrapper().in(CoreRole::getTenantCode, tenantCodes));
            dictDao.remove(Wrappers.getQueryWrapper().in(CoreDict::getTenantCode, tenantCodes));
            userClient.removeTenantAll(tenantCodes);
        }
		return tenantDao.removeByIds(ids);
	}

    @Override
    @Transactional
    public Long save(TenantCreateVO tenant) {
		if (Fc.isNotBlank(tenant.getTenantCode())) {
			JpowerAssert.notTrue(tenantDao.existsByField(CoreTenant::getTenantCode,tenant.getTenantCode()), JpowerError.Business,CODE_EXIST);
		}
		if (Fc.isNotBlank(tenant.getDomain())){
			JpowerAssert.notTrue(tenantDao.existsByField(CoreTenant::getDomain,tenant.getDomain()), JpowerError.Business,DOMAIN_EXIST);
		}

        if (Fc.isBlank(tenant.getTenantCode())){
			List<String> tenantCodeList = tenantDao.listTenantCode();
            tenant.setTenantCode(tenantCode(tenantCodeList));
        }
        if (Fc.isNull(tenant.getAccountNumber())){
            tenant.setAccountNumber(TENANT_ACCOUNT_NUMBER);
        }
        tenant.setLicenseKey(getLicenseKey(tenant.getAccountNumber(),tenant.getExpireTime()));
        if (tenantDao.save(tenant)){
            //创建租户默认部门
            CoreOrg org = new CoreOrg();
            org.setParentId(Fc.toLong(TOP_CODE));
            org.setName(tenant.getTenantName());
            org.setCode(tenant.getTenantCode());
            if (ShieldUtil.isRoot()){
                org.setTenantCode(tenant.getTenantCode());
            }
            org.setAncestorId(TOP_CODE);
            org.setSort(1);
            org.setContactName(tenant.getContactName());
            org.setContactPhone(tenant.getContactPhone());
            org.setAddress(tenant.getAddress());
            orgDao.save(org);
            //创建租户默认角色
            CoreRole role = new CoreRole();
            role.setIsSysRole(Boolean.TRUE);
            role.setName(tenant.getTenantName()+"-管理员");
            role.setParentId(Fc.toLong(TOP_CODE));
            role.setRemark("这是系统内置角色，不要删除，会影响功能");
            if (ShieldUtil.isRoot()){
                role.setTenantCode(tenant.getTenantCode());
            }
            roleDao.save(role);
            //创建租户初始权限

            List<Long> functionIds = functionDao.queryNoMenuIdByTop();

            if (Fc.isNotEmpty(tenant.getFunctionCode())){
                functionIds.addAll(functionDao.getAllIdByCode(tenant.getFunctionCode()));
            }
            roleFunctionDao.saveFunctions(functionIds, role.getId());

            //创建租户默认字典
			List<CoreDict> dictList = dictDao.listByField(CoreDict::getTenantCode, DEFAULT_TENANT_CODE);
			Map<Long,Long> map = new HashMap<>(dictList.size());
			dictList = dictList.stream().peek(dict->{
				dict.setTenantCode(tenant.getTenantCode());
				Long id = Fc.randomSnowFlakeId();
				//把旧ID和新ID的对应关系存储起来
				map.put(dict.getId(),id);
				dict.setId(id);
			}).collect(Collectors.toList());
			dictList = dictList.stream().peek(dict -> {
				if (!Fc.equalsValue(dict.getParentId(),TOP_CODE)){
					dict.setParentId(map.get(dict.getParentId()));
				}
			}).collect(Collectors.toList());
			dictDao.saveBatch(dictList);

            //创建租户默认用户 (必须放到最后创建，因为没有启动分布式事务)
			CoreUserDTO user = new CoreUserDTO();
            user.setLoginId("admin");
            user.setNickName(tenant.getTenantName()+"-管理员");
            user.setUserName(tenant.getTenantName()+"-管理员");
            user.setUserType(UserTypeEnum.USER_TYPE_SYSTEM.getValue());
            user.setBirthday(new Date());
            user.setActivationStatus(Boolean.TRUE);
            user.setOrgId(org.getId());
            user.setTenantCode(tenant.getTenantCode());
            user.setRoleIds(Collections.singletonList(role.getId()));

            R<Long> r = userClient.saveUser(user);
            JpowerAssert.isTrue(r.isStatus(), JpowerError.Rpc, r.getCode(), r.getMessage());
			JpowerAssert.notTrue(Fc.isNull(r.getData()), JpowerError.Rpc, r.getCode(), SAVE_FAILURE);

			CacheUtil.clear(CacheNames.TENANT_KEY);
            return tenant.getId();
        }
        return null;
    }

    @Override
    public boolean setting(List<Long> ids, Integer accountNumber, Date expireTime) {
        String licenseKey = getLicenseKey(accountNumber,expireTime);
        List<CoreTenant> tenantList = new ArrayList<>();
        ids.forEach(id -> {
			CoreTenant tenant = new CoreTenant();
            tenant.setAccountNumber(accountNumber);
            tenant.setExpireTime(expireTime);
            tenant.setId(id);
            tenant.setLicenseKey(licenseKey);
            tenantList.add(tenant);
        });
		CacheUtil.clear(CacheNames.TENANT_KEY);
        return tenantDao.updateBatch(tenantList);
    }

    @Override
    public Map<String, String> config(Long id) {
        return tenantDao.config(id);
    }

    @Override
    public boolean updateConfig(Long id, Map<String, String> config) {
        return tenantDao.updateConfig(id, config);
    }

	@Override
	public Pg<CoreTenant> pageByMap(Map<String, Object> map) {
		return tenantDao.pg(Wrappers.getQueryWrapper(map));
	}

	@Override
	public List<SelectVO> select(String tenantName) {
		return tenantDao.select(tenantName);
	}

	@Override
	public TenantInfoVO queryByDomain(String domain) {
		if (Fc.isBlank(domain) && WebUtil.getRequest() != null){
			domain = WebUtil.getRequest().getServerName();
		}
		domain = StringUtil.removeAllSuffix(domain, "/");
		Optional<CoreTenant> tenantOptional = tenantDao.getByDomain(domain);

		if (tenantOptional.isPresent()){
			CoreTenant tenant = tenantOptional.get();
			return new TenantInfoVO()
					.setConfig(tenantDao.config(tenant.getId()))
					.setTitle(tenant.getTenantName())
					.setDomain(tenant.getDomain())
					.setTenantCode(tenant.getTenantCode());
		}
		return null;
	}

}
