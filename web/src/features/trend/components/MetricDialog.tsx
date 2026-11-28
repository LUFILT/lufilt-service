import { Button } from '../../../shared/ui/Button';
import { Modal } from '../../../shared/ui/Modal';

const metrics = [
    {
        title: '7일 상승 전망',
        benefit: '지금 주목할 키워드를 찾아보세요.',
        description: '앞으로 7일의 상승 신호를 0~100점으로 표현합니다. 점수는 상승 신호의 강도를 나타내며, 확률과 구별해 활용합니다. 첫 발견 14일 미만은 실험적 전망, 직전 7일 표본 부재 시 전망 보류로 표시합니다.',
    },
    {
        title: 'YouTube 광고 표시 없는 영상 수',
        benefit: '키워드가 얼마나 활발하게 다뤄지고 있는지 확인하세요.',
        description: '분야별 추적 채널에서 수집한 공개 영상 중 광고 표시가 없는 영상의 수입니다.',
    },
    {
        title: 'Instagram 광고 표시 없는 게시물 수',
        benefit: '해시태그를 중심으로 콘텐츠의 흐름을 살펴보세요.',
        description: '수집 데이터가 제공되는 경우, 지정한 해시태그의 공개 게시물 중 광고 표시가 없는 게시물 수를 확인할 수 있습니다.',
    },
    {
        title: '기간별 콘텐츠 변화',
        benefit: '최근 관심이 얼마나 커졌는지 비교해 보세요.',
        description: '1일·7일 지표는 직전 동일 기간과 비교합니다. 상세에서는 최근 30일의 콘텐츠 추이도 확인할 수 있습니다.',
    },
    {
        title: '광고 표시 비율',
        benefit: '콘텐츠 증가와 광고 표시 비중을 함께 살펴보세요.',
        description: '광고 표시 여부가 확인된 콘텐츠 중 광고 표시 콘텐츠의 비중입니다. 미확인 항목은 별도로 집계하며, 공개 표기에 따른 분류는 실제 광고 여부와 차이가 있을 수 있습니다.',
    },
    {
        title: 'NAVER 검색 흐름',
        benefit: '키워드에 대한 검색 관심이 커지는 시점을 살펴보세요.',
        description: '같은 키워드의 기간 내 상대 검색 관심도입니다. 각 키워드의 시간에 따른 변화를 읽는 데 활용합니다.',
    },
    {
        title: '데이터 표시 기준',
        benefit: '집계된 숫자와 데이터 수집 상태를 구분해 읽어 보세요.',
        description: '0건은 집계 결과가 0건인 상태, 미수집은 데이터가 아직 확보되지 않은 상태를 뜻합니다.',
    },
];

export function MetricDialog({ onClose }: { onClose: () => void }) {
    return (
        <Modal title="지표 안내" onClose={onClose}>
            <div className="stack">
                <p className="small muted">어떤 키워드가 떠오르고 있을까요? 상승 전망, 콘텐츠 증가, 검색 흐름을 함께 활용해 보세요.</p>
                {metrics.map(({ title, benefit, description }) => (
                    <div key={title}>
                        <b>{title}</b>
                        <p className="small">{benefit}</p>
                        <p className="small muted">{description}</p>
                    </div>
                ))}
            </div>
            <div className="modal-actions">
                <Button variant="primary" onClick={onClose}>확인</Button>
            </div>
        </Modal>
    );
}
