package edu.scau.mis.lwt.service.impl;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 仅验证阿里云 OSS SDK 在 Java 17 运行时可构造/关闭（不发起网络请求）。
 * 真正上传需要配置 OSS_ENDPOINT/OSS_BUCKET/OSS_ACCESS_KEY_ID/OSS_ACCESS_KEY_SECRET 后联调。
 */
class OssClientLoadTest {

    @Test
    void sdkClientCanBeCreatedAndClosed() {
        OSS client = new OSSClientBuilder().build(
                "https://oss-cn-hangzhou.aliyuncs.com", "test-access-key", "test-access-secret");
        assertNotNull(client);
        client.shutdown();
    }
}
