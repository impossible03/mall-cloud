package com.macro.mall.portal.controller;

import com.macro.mall.common.api.CommonResult;
import com.macro.mall.portal.dao.DemoUserDao;
import com.macro.mall.portal.domain.DemoUser;
import io.swagger.annotations.ApiOperation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

/**
 * AES TypeHandler 演示接口
 * 说明：phone 入库为密文，查询返回自动做主密文，直接看返回体的 phone 即明文
 */
@Controller
@RequestMapping("/demo/aes")
public class DemoAesController {

    @Autowired
    private DemoUserDao demoUserDao;

    @ApiOperation("插入(phone 自动加密入库)")
    @RequestMapping(value = "/insert", method = RequestMethod.POST)
    @ResponseBody
    public CommonResult insert(@RequestBody DemoUser user) {
        demoUserDao.insert(user);
        return CommonResult.success(user, "插入成功，phone 已加密入库");
    }

    @ApiOperation("按 id 查询(phone 自动解密返回)")
    @RequestMapping(value = "/get", method = RequestMethod.GET)
    @ResponseBody
    public CommonResult get(@RequestParam Long id) {
        DemoUser user = demoUserDao.selectById(id);
        return CommonResult.success(user, "查询成功，phone 已解密为明文");
    }
}