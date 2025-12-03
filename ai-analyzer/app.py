from fastapi import FastAPI
from pydantic import BaseModel
import logging
import numpy as np
from sklearn.ensemble import IsolationForest

# 配置日志
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI()

# --- 内存“数据库” ---
history_data = [] 
MIN_TRAIN_SIZE = 10  
model = None         

class JobMetric(BaseModel):
    jobId: str
    durationMs: int
    status: str

@app.get("/")
def health_check():
    data_count = len(history_data)
    status = "Training Pending" if data_count < MIN_TRAIN_SIZE else "Model Active"
    return {
        "status": "AI Service is running", 
        "algorithm": "IsolationForest",
        "data_points": data_count,
        "model_status": status
    }

@app.post("/analyze")
def analyze_job(metric: JobMetric):
    global model
    
    # 1. 记录数据
    current_value = metric.durationMs
    history_data.append(current_value)
    
    # 2. 尝试训练模型
    if len(history_data) >= MIN_TRAIN_SIZE and (len(history_data) == MIN_TRAIN_SIZE or len(history_data) % 5 == 0):
        logger.info(f"🔄 正在重新训练模型... (数据量: {len(history_data)})")
        X = np.array(history_data).reshape(-1, 1)
        clf = IsolationForest(contamination=0.1, random_state=42)
        clf.fit(X)
        model = clf
        logger.info("✅ 模型训练完成！")

    # 3. 进行预测
    is_anomaly = False
    score = 0.0
    
    if model:
        # 预测当前数据
        X_pred = np.array([[current_value]])
        
        # --- 关键修改：获取原始数组 ---
        # predict 返回数组: [1] 或 [-1]
        pred_array = model.predict(X_pred)
        
        # decision_function 返回数组: [0.15]
        score_array = model.decision_function(X_pred)
        
        # --- 关键修改：安全地取值并转换类型 ---
        # 取数组的第一个元素，并转成 Python 原生 bool/float
        is_anomaly = bool(pred_array[0] == -1)
        score = float(score_array[0])
        
        if is_anomaly:
            logger.warning(f"🚨 检测到异常! Job: {metric.jobId}, 耗时: {current_value}ms, 分数: {score:.4f}")
        else:
            logger.info(f"✅ 正常任务. Job: {metric.jobId}, 耗时: {current_value}ms")
            
    else:
        logger.info(f"⚠️ 数据不足 ({len(history_data)}/{MIN_TRAIN_SIZE})，跳过 AI 预测")

    return {
        "jobId": metric.jobId,
        "isAnomaly": is_anomaly,
        "score": score,
        "dataPoints": len(history_data)
    }

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=5000)