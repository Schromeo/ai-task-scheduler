from fastapi import FastAPI
from pydantic import BaseModel
import logging

# 配置日志
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI()

# 定义接收的数据格式
class JobMetric(BaseModel):
    jobId: str
    durationMs: int
    status: str

@app.get("/")
def health_check():
    return {"status": "AI Service is running", "model": "IsolationForest"}

@app.post("/analyze")
def analyze_job(metric: JobMetric):
    logger.info(f"收到分析请求: Job {metric.jobId}, 耗时 {metric.durationMs}ms")
    
    # --- 这里以后会放 AI 逻辑 ---
    # 目前我们先做一个简单的“假”判断：如果耗时超过 5000ms 就算异常
    is_anomaly = metric.durationMs > 5000
    
    return {
        "jobId": metric.jobId,
        "isAnomaly": is_anomaly,
        "score": -0.9 if is_anomaly else 0.5 # 假的分数
    }

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=5000)