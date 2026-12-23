package jp.yellowmqo.clientfeatures.camera;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraPanoramaTest {
    @Test public void threeViewsCoverTheEntireForwardHemisphere() {
        for (int polar = 0; polar <= 90; polar++) {
            double a = Math.toRadians(polar);
            for (int azimuth = 0; azimuth < 360; azimuth++) {
                double b = Math.toRadians(azimuth);
                double score = CameraLens.coverage(Math.sin(a)*Math.cos(b), Math.sin(a)*Math.sin(b), Math.cos(a));
                assertTrue("Uncovered direction", score >= 1 / Math.sqrt(5) - 1e-12);
                for (int[] size : new int[][] {{1920,1080},{1080,1080},{1080,1920}}) {
                    double vertical = Math.tan(Math.toRadians(CameraLens.renderFov(180,size[0],size[1])/2));
                    double extent = Math.min(vertical,vertical*size[0]/size[1]);
                    assertTrue(Math.sqrt(1-score*score)/score < extent);
                }
            }
        }
    }

    @Test public void exposureIsReplacedBeforeToneMappingInOriginalAndTransformedSeus() {
        for (String texture : new String[] {"texture2DLod(gaux3,vec2(0.5,0.5),avglod)",
                "textureLod ( colortex6 , vec2 ( 0.5 ) , avglod )"}) {
            String source = "#version 120\n#extension GL_ARB_shader_texture_lod : enable\nvoid AverageExposure(inout vec3 color){color/=pow(" + texture + ".r,1.1);}";
            String result = CameraShaderExposure.source(source);
            assertTrue(result.contains("uniform bool cfSeusExposureEnabled"));
            assertTrue(result.contains("cfSeusExposureEnabled?texture2D(cfPanoramaExposure"));
            assertTrue(result.contains(":" + texture));
            assertTrue(result.indexOf("#extension") < result.indexOf("uniform bool"));
            assertTrue(result.contains(".r,1.1)"));
        }
    }

    @Test public void bslExposureAndUnrelatedShadersAreHandledSeparately() {
        String bsl="#version 330 compatibility\nvoid AutoExposure(){} void main(){float tempExposure = texture ( colortex2 , vec2 ( pw , ph ) ) . r;}";
        String result=CameraShaderExposure.source(bsl);
        assertTrue(result.contains("uniform bool cfBslExposureEnabled"));
        assertTrue(result.contains("?texture(cfPanoramaExposure,vec2(0.5)).r:"));
        String other="#version 120\nvoid main(){gl_FragColor=vec4(1.0);}";
        assertSame(other,CameraShaderExposure.source(other));
    }

    @Test public void vignetteUsesTheOutputImageEvenWhenBslAutoExposureIsDisabled() {
        String seus = "#version 120\nvoid AverageExposure(){} void Vignette(inout vec3 color){float dist=distance(texcoord.st,vec2(0.5f))*2.0f;}";
        String bsl = "#version 330 compatibility\nvoid BSLTonemap(){} void main(){float screenDist=length(texCoord - 0.5);}";
        for (String source : new String[] {seus,bsl}) {
            String result=CameraShaderExposure.source(source);
            assertTrue(result.contains("uniform bool cfPanoramaEnabled"));
            assertTrue(result.contains("vec2 cfPanoramaUV(vec2 p)"));
            assertTrue(result.contains("if(!cfPanoramaEnabled)return p;"));
            assertTrue(result.contains(source==seus?"distance(cfPanoramaUV(texcoord.st)":"length(cfPanoramaUV(texCoord)"));
            assertFalse(result.contains("cfPanoramaExposure"));
        }
    }
}
