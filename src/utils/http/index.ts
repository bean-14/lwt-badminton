import Axios, {
  type AxiosInstance,
  type AxiosRequestConfig,
  type CustomParamsSerializer
} from "axios";
import type {
  PureHttpError,
  RequestMethods,
  PureHttpResponse,
  PureHttpRequestConfig
} from "./types.d";
import { stringify } from "qs";
import NProgress from "../progress";
import { getToken, formatToken } from "@/utils/auth";
import { resolveApiBaseUrl } from "@/utils/apiBase";
import { handleAuthExpired } from "@/utils/session";
import {
  isAuthErrorCode,
  resolveAxiosError,
  resolveErrorMessage
} from "./error";

// 相关配置请参考：www.axios-js.com/zh-cn/docs/#axios-request-config-1
const defaultConfig: AxiosRequestConfig = {
  // 后端API地址：优先 VITE_API_URL；未配置时开发环境回退 localhost:8080，生产环境走同源相对路径
  baseURL: resolveApiBaseUrl(),
  // 请求超时时间
  timeout: 10000,
  headers: {
    Accept: "application/json, text/plain, */*",
    "Content-Type": "application/json",
    "X-Requested-With": "XMLHttpRequest"
  },
  // 数组格式参数序列化（https://github.com/axios/axios/issues/5142）
  paramsSerializer: {
    serialize: stringify as unknown as CustomParamsSerializer
  }
};

/** 登录/注册接口本身不参与“登录失效跳登录”的处理 */
function isAuthEndpoint(url?: string): boolean {
  return (
    !!url && ["/auth/login", "/auth/register"].some(path => url.endsWith(path))
  );
}

class PureHttp {
  constructor() {
    this.httpInterceptorsRequest();
    this.httpInterceptorsResponse();
  }

  /** 初始化配置对象 */
  private static initConfig: PureHttpRequestConfig = {};

  /** 保存当前`Axios`实例对象 */
  private static axiosInstance: AxiosInstance = Axios.create(defaultConfig);

  /** 请求拦截 */
  private httpInterceptorsRequest(): void {
    PureHttp.axiosInstance.interceptors.request.use(
      async (config: PureHttpRequestConfig): Promise<any> => {
        // 开启进度条动画
        NProgress.start();
        // multipart 上传（FormData，如头像）：移除默认 application/json，
        // 交由浏览器 / axios 自动生成带 boundary 的 Content-Type，避免后端解析失败
        if (
          typeof FormData !== "undefined" &&
          config.data instanceof FormData
        ) {
          const headers: any = config.headers;
          if (headers && typeof headers.delete === "function") {
            headers.delete("Content-Type");
          } else if (headers) {
            delete headers["Content-Type"];
          }
        }
        // 优先判断post/get等方法是否传入回调，否则执行初始化设置等回调
        if (typeof config.beforeRequestCallback === "function") {
          config.beforeRequestCallback(config);
          return config;
        }
        if (PureHttp.initConfig.beforeRequestCallback) {
          PureHttp.initConfig.beforeRequestCallback(config);
          return config;
        }
        /** 请求白名单，放置一些不需要`token`的接口 */
        const whiteList = ["/auth/login", "/auth/register"];
        if (whiteList.some(url => config.url?.endsWith(url))) {
          return config;
        }
        return new Promise((resolve, reject) => {
          const data = getToken();
          if (!data?.accessToken) {
            resolve(config);
            return;
          }
          const now = new Date().getTime();
          const expired = Number(data.expires) - now <= 0;
          if (expired) {
            // 本地 token 已过期：不放行请求，清理会话并跳转登录页
            NProgress.done();
            void handleAuthExpired();
            const expiredError: any = new Error("登录已过期，请重新登录");
            expiredError.isAuthExpired = true;
            reject(expiredError);
            return;
          }
          config.headers["Authorization"] = formatToken(data.accessToken);
          resolve(config);
        });
      },
      error => {
        return Promise.reject(error);
      }
    );
  }

  /** 响应拦截 */
  private httpInterceptorsResponse(): void {
    const instance = PureHttp.axiosInstance;
    instance.interceptors.response.use(
      (response: PureHttpResponse) => {
        const $config = response.config;
        // 关闭进度条动画
        NProgress.done();
        // 优先判断post/get等方法是否传入回调，否则执行初始化设置等回调
        if (typeof $config.beforeResponseCallback === "function") {
          $config.beforeResponseCallback(response);
          return response.data;
        }
        if (PureHttp.initConfig.beforeResponseCallback) {
          PureHttp.initConfig.beforeResponseCallback(response);
          return response.data;
        }
        // 处理后端统一响应格式 Result<T>：{ code: 200, msg: "success", data: T }
        const body = response.data;
        if (body && typeof body.code === "number") {
          if (body.code === 200) {
            return body.data;
          }
          // 401 / 1004 / 1005：登录失效，清会话并跳登录页（登录/注册接口除外）
          if (isAuthErrorCode(body.code) && !isAuthEndpoint($config?.url)) {
            void handleAuthExpired();
          }
          return Promise.reject(
            new Error(resolveErrorMessage(body.code, body.msg))
          );
        }
        return body;
      },
      (error: PureHttpError) => {
        const $error = error;
        $error.isCancelRequest = Axios.isCancel($error);
        // 关闭进度条动画
        NProgress.done();
        if ($error.isCancelRequest) {
          return Promise.reject($error);
        }
        // 请求拦截器抛出的“本地 token 已过期”错误：保留原提示
        if (($error as any).isAuthExpired) {
          return Promise.reject($error);
        }
        // HTTP 401 同样按登录失效处理
        const status = $error?.response?.status;
        const bodyCode = ($error?.response?.data as any)?.code;
        if (
          (isAuthErrorCode(status) || isAuthErrorCode(bodyCode)) &&
          !isAuthEndpoint($error?.config?.url)
        ) {
          void handleAuthExpired();
        }
        // 统一转为中文错误提示（保留后端中文业务原因）
        const message = resolveAxiosError($error, "请求失败");
        const wrapped: any = new Error(message || "请求失败");
        wrapped.isCancelRequest = $error.isCancelRequest;
        wrapped.code = $error?.code;
        wrapped.response = $error?.response;
        return Promise.reject(wrapped);
      }
    );
  }

  /** 通用请求工具函数 */
  public request<T>(
    method: RequestMethods,
    url: string,
    param?: AxiosRequestConfig,
    axiosConfig?: PureHttpRequestConfig
  ): Promise<T> {
    const config = {
      method,
      url,
      ...param,
      ...axiosConfig
    } as PureHttpRequestConfig;

    // 单独处理自定义请求/响应回调
    return new Promise((resolve, reject) => {
      PureHttp.axiosInstance
        .request(config)
        .then((response: undefined) => {
          resolve(response);
        })
        .catch(error => {
          reject(error);
        });
    });
  }

  /** 单独抽离的`post`工具函数 */
  public post<T, P>(
    url: string,
    params?: AxiosRequestConfig<P>,
    config?: PureHttpRequestConfig
  ): Promise<T> {
    return this.request<T>("post", url, params, config);
  }

  /** 单独抽离的`get`工具函数 */
  public get<T, P>(
    url: string,
    params?: AxiosRequestConfig<P>,
    config?: PureHttpRequestConfig
  ): Promise<T> {
    return this.request<T>("get", url, params, config);
  }
}

export const http = new PureHttp();
