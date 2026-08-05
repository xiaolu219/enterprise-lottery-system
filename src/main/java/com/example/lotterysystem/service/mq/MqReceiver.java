package com.example.lotterysystem.service.mq;

import cn.hutool.core.date.DateUtil;
import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.JacksonUtil;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.common.utils.MailUtil;
import com.example.lotterysystem.common.utils.SMSUtil;
import com.example.lotterysystem.controller.param.DrawPrizeParam;
import com.example.lotterysystem.dao.dataobject.ActivityPrizeDO;
import com.example.lotterysystem.dao.dataobject.WinningRecordDO;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.dao.mapper.FailedMessageMapper;
import com.example.lotterysystem.dao.mapper.WinningRecordMapper;
import com.example.lotterysystem.service.DrawPrizeService;
import com.example.lotterysystem.service.activitystatus.ActivityStatusManager;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import com.example.lotterysystem.service.enums.ActivityPrizeStatusEnum;
import com.example.lotterysystem.service.enums.ActivityPrizeTiersEnum;
import com.example.lotterysystem.service.enums.ActivityStatusEnum;
import com.example.lotterysystem.service.enums.ActivityUserStatusEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.example.lotterysystem.common.config.DirectRabbitConfig.QUEUE_NAME;

/**
 * @author: yibo
 */
@Component
@RabbitListener(queues = QUEUE_NAME)
public class MqReceiver {

    private static final Logger logger =
            LoggerFactory.getLogger(MqReceiver.class);

    private static final String DRAW_IDEMPOTENCY_PREFIX =
            "LOTTERY_DRAW_";

    private static final long DRAW_IDEMPOTENCY_TIMEOUT =
            60L * 60 * 24 * 7;
    @Autowired
    private DrawPrizeService drawPrizeService;
    @Autowired
    private ActivityStatusManager activityStatusManager;
    @Autowired
    private ThreadPoolTaskExecutor threadPoolTaskExecutor;
    @Autowired
    private MailUtil mailUtil;
    @Autowired
    private SMSUtil smsUtil;
    @Autowired
    private ActivityPrizeMapper activityPrizeMapper;
    @Autowired
    private WinningRecordMapper winningRecordMapper;

    @Autowired
    private FailedMessageMapper failedMessageMapper;
    @Autowired
    private RedisUtil redisUtil;

    @RabbitHandler
    public void process(
            Map<String, String> message)
            throws Exception {

        logger.info(
                "MQ成功接收到消息，message:{}",
                JacksonUtil.writeValueAsString(message)
        );

        String paramString =
                message.get("messageData");

        DrawPrizeParam param =
                JacksonUtil.readValue(
                        paramString,
                        DrawPrizeParam.class
                );

        String messageId =
                message.get("messageId");

        if (messageId == null
                || messageId.isBlank()) {
            messageId = "legacy";
        }

        String idempotencyKey =
                DRAW_IDEMPOTENCY_PREFIX
                        + param.getActivityId()
                        + "_"
                        + param.getPrizeId();

        /*
         * SET NX 是原子操作。
         * 同一活动、同一奖品仅允许一个消费者取得处理权。
         */
        boolean acquired =
                redisUtil.setIfAbsent(
                        idempotencyKey,
                        messageId,
                        DRAW_IDEMPOTENCY_TIMEOUT
                );

        if (!acquired) {
            logger.info(
                    "忽略重复抽奖消息，messageId={}, key={}",
                    messageId,
                    idempotencyKey
            );
            return;
        }

        try {
            if (!drawPrizeService
                    .checkDrawPrizeParam(param)) {

                /*
                 * 参数当前无效不代表业务永远不能执行。
                 * 释放幂等键，允许后续合法请求重新处理。
                 */
                redisUtil.del(idempotencyKey);
                return;
            }

            statusConvert(param);

            List<WinningRecordDO> winningRecordDOList =
                    drawPrizeService
                            .saveWinnerRecords(param);

            syncExecute(winningRecordDOList);

            markFailedMessageSucceeded(messageId);

        } catch (ServiceException e) {
            logger.error(
                    "处理 MQ 消息异常！{}:{}",
                    e.getCode(),
                    e.getMessage(),
                    e
            );

            try {
                rollback(param);
            } catch (Exception rollbackException) {
                logger.error(
                        "MQ业务补偿失败，messageId={}",
                        messageId,
                        rollbackException
                );

                e.addSuppressed(rollbackException);
            } finally {
                /*
                 * 业务失败后释放处理权，
                 * 允许 RabbitMQ 重投消息重新执行。
                 */
                redisUtil.del(idempotencyKey);
            }

            throw e;

        } catch (Exception e) {
            logger.error(
                    "处理 MQ 消息异常！",
                    e
            );

            try {
                rollback(param);
            } catch (Exception rollbackException) {
                logger.error(
                        "MQ业务补偿失败，messageId={}",
                        messageId,
                        rollbackException
                );

                e.addSuppressed(rollbackException);
            } finally {
                redisUtil.del(idempotencyKey);
            }

            throw e;
        }
    }

    /**
     * 重试消息只有在抽奖业务真正完成后，
     * 才能标记为成功。
     *
     * 普通消息在 failed_message 表中不存在，
     * 更新结果为0，不影响正常业务。
     */
    private void markFailedMessageSucceeded(
            String messageId) {

        if (failedMessageMapper == null
                || messageId == null
                || messageId.isBlank()) {
            return;
        }

        int updated =
                failedMessageMapper
                        .markSucceeded(messageId);

        if (updated > 0) {
            logger.info(
                    "死信重试业务处理成功，messageId={}",
                    messageId
            );
        }
    }
    /**
     * 处理抽奖异常的回滚行为：恢复处理请求之前的库表状态
     *
     * @param param
     */
    private void rollback(DrawPrizeParam param) {
        // 状态补偿和中奖记录补偿相互独立。
        // 不能因为状态无需回滚，就跳过中奖记录清理。
        if (statusNeedRollback(param)) {
            rollbackStatus(param);
        }

        if (winnerNeedRollback(param)) {
            rollbackWinner(param);
        }
    }
    /**
     * 回滚中奖记录：删除奖品下的中奖者
     *
     * @param param
     */
    private void rollbackWinner(DrawPrizeParam param) {
        drawPrizeService.deleteRecords(param.getActivityId(), param.getPrizeId());
    }

    private boolean winnerNeedRollback(DrawPrizeParam param) {
        // 判断活动中的奖品是否存在中奖者
        int count = winningRecordMapper.countByAPId(param.getActivityId(), param.getPrizeId());
        return count > 0;
    }

    /**
     * 恢复相关状态
     *
     * @param param
     */
    private void rollbackStatus(DrawPrizeParam param) {
        // 涉及状态的恢复，使用 ActivityStatusManager
        ConvertActivityStatusDTO convertActivityStatusDTO = new ConvertActivityStatusDTO();
        convertActivityStatusDTO.setActivityId(param.getActivityId());
        convertActivityStatusDTO.setTargetActivityStatus(ActivityStatusEnum.RUNNING);
        convertActivityStatusDTO.setPrizeId(param.getPrizeId());
        convertActivityStatusDTO.setTargetPrizeStatus(ActivityPrizeStatusEnum.INIT);
        convertActivityStatusDTO.setUserIds(
                param.getWinnerList().stream()
                        .map(DrawPrizeParam.Winner::getUserId)
                        .collect(Collectors.toList())
        );
        convertActivityStatusDTO.setTargetUserStatus(ActivityUserStatusEnum.INIT);
        activityStatusManager.rollbackHandlerEvent(convertActivityStatusDTO);

    }

    private boolean statusNeedRollback(DrawPrizeParam param) {
        ActivityPrizeDO activityPrizeDO =
                activityPrizeMapper.selectByAPId(
                        param.getActivityId(),
                        param.getPrizeId()
                );

        if (activityPrizeDO == null) {
            logger.warn(
                    "判断状态补偿时未找到活动奖品关系，activityId={}, prizeId={}",
                    param.getActivityId(),
                    param.getPrizeId()
            );
            return false;
        }

        return ActivityPrizeStatusEnum.COMPLETED
                .name()
                .equalsIgnoreCase(
                        activityPrizeDO.getStatus()
                );
    }
    /**
     * 并发处理抽奖后续流程
     *
     * @param winningRecordDOList
     */
    private void syncExecute(List<WinningRecordDO> winningRecordDOList) {
        // 通过线程池 threadPoolTaskExecutor
        // 扩展：加入策略模式或者其他设计模式来完成后续的异步操作
        // 短信通知
        threadPoolTaskExecutor.execute(()->sendMessage(winningRecordDOList));
        // 邮件通知
        threadPoolTaskExecutor.execute(()->sendMail(winningRecordDOList));
    }

    /**
     * 发邮件
     *
     * @param winningRecordDOList
     */
    private void sendMail(List<WinningRecordDO> winningRecordDOList) {
        if (CollectionUtils.isEmpty(winningRecordDOList)) {
            logger.info("中奖列表为空，不用发邮件！");
            return;
        }
        for (WinningRecordDO winningRecordDO : winningRecordDOList) {
            // Hi,胡一博。恭喜你在抽奖活动活动中获得二等奖:吹风机。获奖奖时间为18:18:44,请尽快领取您的奖励
            String context = "Hi，" + winningRecordDO.getWinnerName() + "。恭喜你在"
                        + winningRecordDO.getActivityName() + "活动中获得"
                        + ActivityPrizeTiersEnum.forName(winningRecordDO.getPrizeTier()).getMessage()
                        + "：" + winningRecordDO.getPrizeName() + "。获奖时间为"
                        + DateUtil.formatTime(winningRecordDO.getWinningTime()) + "，请尽快领 取您的奖励！";
            mailUtil.sendSampleMail(winningRecordDO.getWinnerEmail(),
                    "中奖通知", context);
        }
    }

    /**
     * 发短信
     *
     * @param winningRecordDOList
     */
    private void sendMessage(List<WinningRecordDO> winningRecordDOList) {
        if (CollectionUtils.isEmpty(winningRecordDOList)) {
            logger.info("中奖列表为空，不用发短信！");
            return;
        }
        for (WinningRecordDO winningRecordDO : winningRecordDOList) {
            Map<String, String> map = new HashMap<>();
            map.put("name", winningRecordDO.getWinnerName());
            map.put("activityName", winningRecordDO.getActivityName());
            map.put("prizeTiers", ActivityPrizeTiersEnum.forName(winningRecordDO.getPrizeTier()).getMessage());
            map.put("prizeName", winningRecordDO.getPrizeName());
            map.put("winningTime", DateUtil.formatTime(winningRecordDO.getWinningTime()));
            smsUtil.sendMessage("SMS_465985911",
                    winningRecordDO.getWinnerPhoneNumber().getValue(),
                    JacksonUtil.writeValueAsString(map));
        }
    }

    /**
     * 状态扭转
     *
     * @param param
     */
    private void statusConvert(DrawPrizeParam param) {
        ConvertActivityStatusDTO convertActivityStatusDTO = new ConvertActivityStatusDTO();
        convertActivityStatusDTO.setActivityId(param.getActivityId());
        convertActivityStatusDTO.setTargetActivityStatus(ActivityStatusEnum.COMPLETED);
        convertActivityStatusDTO.setPrizeId(param.getPrizeId());
        convertActivityStatusDTO.setTargetPrizeStatus(ActivityPrizeStatusEnum.COMPLETED);
        convertActivityStatusDTO.setUserIds(
                param.getWinnerList().stream()
                        .map(DrawPrizeParam.Winner::getUserId)
                        .collect(Collectors.toList())
        );
        convertActivityStatusDTO.setTargetUserStatus(ActivityUserStatusEnum.COMPLETED);
        activityStatusManager.handlerEvent(convertActivityStatusDTO);
    }

//    private void statusConvert(DrawPrizeParam param) {
//
//        // 问题：
//        // 1、活动状态扭转有依赖性，导致代码维护性差
//        // 2、状态扭转条件可能会扩展，当前写法，扩展性差，维护性差
//        // 3、代码的灵活性、扩展性、维护性极差
//        // 解决方案：设计模式（责任链设计模式、策略模式）
//
//
//        // 活动: RUNNING-->COMPLETED ??  全部奖品抽完之后才改变状态
//        // 奖品：INIT-->COMPLETED
//        // 人员列表: INIT-->COMPLETED
//
//        // 1 扭转奖品状态
//        // 查询活动关联的奖品信息
//        // 条件判断是否符合扭转奖品状态：判断当前状态是否 不是COMPLETED，如果不是，要扭转
//        // 才去扭转
//
//        // 2 扭转人员状态
//        // 查询活动关联的人员信息
//        // 条件判断是否符合扭转人员状态：判断当前状态是否 不是COMPLETED，如果不是，要扭转
//        // 才去扭转
//
//        // 4、扭转xxx状态
//
//        // 3 扭转活动状态（必须再扭转奖品状态之后完成）
//        // 查询活动信息
//        // 条件判断是否符合扭转活动状态：才改变状态
//        //      判断当前状态是否 不是COMPLETED，如果不是，
//        //      且全部奖品抽完之后，
//        //      （且xxx状态扭转）
//        // 才去扭转
//
//
//        // 4 更新活动完整信息缓存
//
//    }

}
