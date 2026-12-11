package com.macro.mall.admin.service.impl;

import com.macro.mall.mapper.CmsPrefrenceAreaMapper;
import com.macro.mall.model.CmsPrefrenceArea;
import com.macro.mall.model.CmsPrefrenceAreaExample;
import com.macro.mall.admin.service.CmsPrefrenceAreaService;
import org.springframework.stereotype.Service;

import java.util.List;

import lombok.RequiredArgsConstructor;
/**
 * 商品优选管理Service实现类
 * Created by macro on 2018/6/1.
 */
@Service
@RequiredArgsConstructor
public class CmsPrefrenceAreaServiceImpl implements CmsPrefrenceAreaService {
    private final CmsPrefrenceAreaMapper prefrenceAreaMapper;

    @Override
    public List<CmsPrefrenceArea> listAll() {
        return prefrenceAreaMapper.selectByExample(new CmsPrefrenceAreaExample());
    }
}
