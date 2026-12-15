package com.protectyou.claims.claims;

import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@TestConfiguration
public class CaseloadSqlCountingTestConfiguration {
    @Bean
    CaseloadSqlStatementCounter caseloadSqlStatementCounter() {
        return new CaseloadSqlStatementCounter();
    }

    @Bean
    static BeanPostProcessor countingDataSourceBeanPostProcessor(
        CaseloadSqlStatementCounter counter
    ) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if ("dataSource".equals(beanName) && bean instanceof DataSource dataSource) {
                    return ProxyDataSourceBuilder.create(dataSource)
                        .name("caseload-test-data-source")
                        .listener(counter)
                        .build();
                }
                return bean;
            }
        };
    }

    public static class CaseloadSqlStatementCounter implements QueryExecutionListener {
        private final AtomicInteger statementCount = new AtomicInteger();

        @Override
        public void beforeQuery(ExecutionInfo executionInfo, List<QueryInfo> queryInfoList) {
        }

        @Override
        public void afterQuery(ExecutionInfo executionInfo, List<QueryInfo> queryInfoList) {
            statementCount.addAndGet(queryInfoList.size());
        }

        public void reset() {
            statementCount.set(0);
        }

        public int count() {
            return statementCount.get();
        }
    }
}
