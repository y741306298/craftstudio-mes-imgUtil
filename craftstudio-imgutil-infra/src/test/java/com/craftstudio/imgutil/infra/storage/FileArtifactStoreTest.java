package com.craftstudio.imgutil.infra.storage;

import com.craftstudio.imgutil.infra.config.GraphicsProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FileArtifactStoreTest {
    @Test
    void buildsPublicUrlFromTheUploadBucketAndInternalEndpoint() throws Exception {
        var config = oss("http://oss-cn-hangzhou-internal.aliyuncs.com");

        assertEquals("https://actual-bucket.oss-cn-hangzhou.aliyuncs.com/imgutil/task/test%20mask%23.svg",
                FileArtifactStore.publicOssUrl(config, "imgutil/task/test mask#.svg"));
    }

    @Test
    void acceptsRegionalEndpointWithoutScheme() throws Exception {
        assertEquals("https://actual-bucket.oss-cn-shanghai.aliyuncs.com/imgutil/task/result.svg",
                FileArtifactStore.publicOssUrl(oss("oss-cn-shanghai.aliyuncs.com"), "imgutil/task/result.svg"));
    }

    @Test
    void leavesCustomEndpointForCallerToResolve() throws Exception {
        assertNull(FileArtifactStore.publicOssUrl(oss("https://oss.private.example"), "imgutil/task/result.svg"));
    }

    private GraphicsProperties.Oss oss(String endpoint) {
        return new GraphicsProperties.Oss(true, endpoint, "actual-bucket", "key", "secret", "imgutil");
    }
}
