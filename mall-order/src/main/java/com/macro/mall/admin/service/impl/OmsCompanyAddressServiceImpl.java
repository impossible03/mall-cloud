package com.macro.mall.admin.service.impl;

import com.macro.mall.mapper.OmsCompanyAddressMapper;
import com.macro.mall.model.OmsCompanyAddress;
import com.macro.mall.model.OmsCompanyAddressExample;
import com.macro.mall.admin.service.OmsCompanyAddressService;
import org.springframework.stereotype.Service;

import java.util.List;

import lombok.RequiredArgsConstructor;
/**
 * 收货地址管理Service实现类
 * Created by macro on 2018/10/18.
 */
@Service
@RequiredArgsConstructor
public class OmsCompanyAddressServiceImpl implements OmsCompanyAddressService {
    private final OmsCompanyAddressMapper companyAddressMapper;
    @Override
    public List<OmsCompanyAddress> list() {
        return companyAddressMapper.selectByExample(new OmsCompanyAddressExample());
    }
}
